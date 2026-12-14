package com.loglens.worker;

import com.loglens.integration.*;
import com.loglens.service.NotificationDeliveryService;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationWorker {
    private static final Logger LOG=LoggerFactory.getLogger(NotificationWorker.class);
    private final PushClient client;private final NotificationDeliveryService deliveries;private final AtomicBoolean running=new AtomicBoolean();
    public NotificationWorker(PushClient client,NotificationDeliveryService deliveries){this.client=client;this.deliveries=deliveries;}
    @Scheduled(fixedDelayString="${loglens.push.poll-delay-ms:1000}")
    public void processNext(){
        if(!client.isReady()||!running.compareAndSet(false,true))return;
        NotificationDeliveryService.Delivery delivery=null;
        try{
            Optional<NotificationDeliveryService.Delivery> next=deliveries.claimNext();if(!next.isPresent())return;delivery=next.get();
            if(!delivery.eligible){deliveries.skipped(delivery);return;}
            client.send(delivery.token,delivery.id,delivery.logId,delivery.recipientId);deliveries.sent(delivery);
        }catch(RuntimeException failure){
            if(delivery!=null){try{deliveries.failed(delivery,failure instanceof ProcessingFailure?(ProcessingFailure)failure:new ProcessingFailure("PUSH_INTERNAL_ERROR"));}
                catch(RuntimeException storage){LOG.warn("Cannot update push {}; lease recovery will retry",delivery.id);}}
            else LOG.warn("Notification queue unavailable; will retry on next tick");
        }finally{running.set(false);}
    }
}
