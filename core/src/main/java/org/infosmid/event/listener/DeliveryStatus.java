package org.infosmid.event.listener;

/** The status of an event delivery (entity EVENT_DELIVERY). */
enum DeliveryStatus {
    DELIVERED, IGNORED, DISCARDED, FAILED, DEAD_LETTERED, UNKNOWN
}
