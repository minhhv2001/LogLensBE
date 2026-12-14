package com.loglens;

import com.loglens.config.ProcessingProperties;
import com.loglens.integration.ProcessingFailure;
import com.loglens.oracle.entity.*;
import com.loglens.oracle.repository.*;
import com.loglens.service.NotificationDeliveryService;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationDeliveryServiceTest {
    private final LlNotificationRepository notices=mock(LlNotificationRepository.class);
    private final LlDeveloperRepository developers=mock(LlDeveloperRepository.class);
    private final PlatformTransactionManager manager=mock(PlatformTransactionManager.class);
    private final ProcessingProperties properties=new ProcessingProperties();
    private final NotificationDeliveryService deliveries=new NotificationDeliveryService(notices,developers,properties,manager);
    private LlNotification notice;private LlDeveloper developer;
    @BeforeEach void setup(){
        when(manager.getTransaction(any())).thenAnswer(i->new SimpleTransactionStatus());
        notice=new LlNotification();notice.setId(1L);notice.setIdLog(3L);notice.setIdDeveloper(4L);notice.setNextPushDate(Instant.now().minusSeconds(10));
        developer=new LlDeveloper();developer.setId(4L);developer.setStatus(1);developer.setFcmToken("fixture-device-token");
        when(developers.findById(4L)).thenReturn(Optional.of(developer));when(notices.findById(1L)).thenReturn(Optional.of(notice));
        when(notices.findPushClaimable(any(),any())).thenReturn(new PageImpl<>(Collections.singletonList(notice)));
        when(notices.claimPush(eq(1L),any(),any(),eq(5))).thenAnswer(i->{notice.setCountPush(notice.getCountPush()+1);notice.setNextPushDate(i.getArgument(2));return 1;});
        when(notices.finishPush(anyLong(),anyInt(),any(),anyString(),any(),any(),any(),any())).thenReturn(1);
    }
    @Test void deliveryClaimHasAttemptAndTimestampFence(){NotificationDeliveryService.Delivery d=deliveries.claimNext().get();assertThat(d.eligible).isTrue();assertThat(d.attempt).isEqualTo(1);assertThat(d.lease).isEqualTo(notice.getNextPushDate());assertThat(d.token).isEqualTo("fixture-device-token");verify(manager).commit(any());}
    @Test void rateLimitRemainsPendingAndHonorsRetryAfter(){NotificationDeliveryService.Delivery d=deliveries.claimNext().get();Instant before=Instant.now();assertThat(deliveries.failed(d,new ProcessingFailure("FCM_HTTP_429",120,false))).isTrue();verify(notices).finishPush(eq(1L),eq(1),eq(d.lease),eq("PENDING"),argThat(time->!time.isBefore(before.plusSeconds(119))),isNull(),eq("FCM_HTTP_429"),any());}
    @Test void lateCompletionCannotOverwriteANewerAttempt(){NotificationDeliveryService.Delivery d=deliveries.claimNext().get();doReturn(0).when(notices).finishPush(anyLong(),anyInt(),any(),anyString(),any(),any(),any(),any());assertThat(deliveries.sent(d)).isFalse();verify(notices).finishPush(eq(1L),eq(1),eq(d.lease),eq("SENT"),any(),any(),isNull(),any());}
    @Test void unregisteredDeviceSkipsOnlyThisNotificationWithoutClearingNewDeviceToken(){NotificationDeliveryService.Delivery d=deliveries.claimNext().get();deliveries.failed(d,new ProcessingFailure("FCM_DEVICE_UNREGISTERED",0,true));verify(notices).finishPush(eq(1L),eq(1),eq(d.lease),eq("SKIPPED"),any(),isNull(),eq("FCM_DEVICE_UNREGISTERED"),any());verify(developers,never()).save(any());assertThat(notice.getReadDate()).isNull();}
    @Test void finalAttemptCrashIsRetiredWhenLeaseExpires(){notice.setCountPush(5);assertThat(deliveries.claimNext()).isEmpty();verify(notices).retireExhaustedPush(eq(1L),any(),eq(5));verify(notices,never()).claimPush(anyLong(),any(),any(),anyInt());}
    @Test void inactiveDeveloperIsNotEligibleForPush(){developer.setStatus(0);assertThat(deliveries.claimNext().get().eligible).isFalse();}
    @Test void failureAtLastAttemptIsFailedRatherThanFalseSent(){NotificationDeliveryService.Delivery d=new NotificationDeliveryService.Delivery(1L,3L,5,Instant.now().plusSeconds(180),"fixture",true);deliveries.failed(d,new ProcessingFailure("FCM_HTTP_503"));verify(notices).finishPush(eq(1L),eq(5),eq(d.lease),eq("FAILED"),any(),isNull(),eq("FCM_HTTP_503"),any());}
}
