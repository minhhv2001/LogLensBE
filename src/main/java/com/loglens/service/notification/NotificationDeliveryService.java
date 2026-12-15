package com.loglens.service.notification;

import com.loglens.client.model.ProcessingFailure;
import com.loglens.service.notification.model.object.PushDelivery;

import java.util.Map;
import java.util.Optional;

public interface NotificationDeliveryService {

    Optional<PushDelivery> claimNext();

    Map<String, String> preview(PushDelivery delivery);

    boolean sent(PushDelivery delivery);

    boolean skipped(PushDelivery delivery);

    boolean failed(PushDelivery delivery, ProcessingFailure error);
}
