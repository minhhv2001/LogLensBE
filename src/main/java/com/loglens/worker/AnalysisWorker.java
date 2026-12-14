package com.loglens.worker;

import com.loglens.integration.*;
import com.loglens.service.AnalysisQueueService;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AnalysisWorker {
    private static final Logger LOG=LoggerFactory.getLogger(AnalysisWorker.class);
    private final LogAnalysisClient client;private final AnalysisQueueService queue;private final AtomicBoolean running=new AtomicBoolean();
    private volatile long cooldownUntil;
    @org.springframework.beans.factory.annotation.Value("${loglens.analysis.max-requests-per-minute:3}")private int maxPerMinute=3;
    @org.springframework.beans.factory.annotation.Value("${loglens.analysis.max-requests-per-day:100}")private int maxPerDay=100;
    private long minuteIndex=Long.MIN_VALUE,dayIndex=Long.MIN_VALUE;private int minuteCalls,dayCalls;
    public AnalysisWorker(LogAnalysisClient client,AnalysisQueueService queue){this.client=client;this.queue=queue;}
    private boolean budgetAvailable(){
        long day=Math.floorDiv(System.currentTimeMillis(),86400000L),minute=Math.floorDiv(System.nanoTime(),60000000000L);
        if(day!=dayIndex){dayIndex=day;dayCalls=0;}if(minute!=minuteIndex){minuteIndex=minute;minuteCalls=0;}
        boolean daily=dayCalls>=Math.max(1,maxPerDay),perMinute=minuteCalls>=Math.max(1,maxPerMinute);
        if(!daily&&!perMinute)return true;
        long seconds=daily?Math.max(1,(day+1)*86400-System.currentTimeMillis()/1000):60;
        cooldownUntil=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(seconds);
        LOG.warn("AI request budget reached ({}); queued jobs remain pending",daily?"daily":"per-minute");return false;
    }
    @Scheduled(fixedDelayString="${loglens.analysis.poll-delay-ms:15000}")
    public void processNext(){
        if((cooldownUntil!=0&&cooldownUntil-System.nanoTime()>0)||!client.isReady()||!running.compareAndSet(false,true))return;
        AnalysisQueueService.Claim claim=null;
        try{
            if(!budgetAvailable())return;
            Optional<AnalysisQueueService.Claim> next=queue.claimNext();if(!next.isPresent())return;claim=next.get();
            if(!claim.resultExists){minuteCalls++;dayCalls++;}
            AnalysisResult result=claim.resultExists?null:client.analyze(claim.log);
            if(!queue.complete(claim,result))LOG.info("Discarded expired analysis lease for job {}",claim.jobId);
        }catch(RuntimeException failure){
            if(failure instanceof ProcessingFailure){ProcessingFailure provider=(ProcessingFailure)failure;String code=provider.getMessage();
                if("AI_HTTP_429".equals(code)||"AI_HTTP_401".equals(code)||"AI_HTTP_403".equals(code)){
                    int seconds=Math.max("AI_HTTP_429".equals(code)?60:300,provider.getRetryAfterSeconds());
                    cooldownUntil=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(seconds);
                }
            }
            if(claim!=null){try{queue.fail(claim,failure instanceof ProcessingFailure?(ProcessingFailure)failure:new ProcessingFailure("ANALYSIS_INTERNAL_ERROR"));}
                catch(RuntimeException storage){LOG.warn("Cannot update failed analysis job {}; lease recovery will retry",claim.jobId);}}
            else LOG.warn("Analysis queue unavailable; will retry on next tick");
        }finally{running.set(false);}
    }
}
