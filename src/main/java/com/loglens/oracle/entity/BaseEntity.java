package com.loglens.oracle.entity;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.MappedSuperclass;
import javax.persistence.PrePersist;
import javax.persistence.PreUpdate;
import java.time.Instant;

/**
 * Audit timestamps are UTC, matching Oracle TIMESTAMP(6) columns.
 */
@Getter
@Setter
@MappedSuperclass
public abstract class BaseEntity {

    @Column(name = "CREATED_DATE", nullable = false, updatable = false)
    private Instant createdDate;

    @Column(name = "MODIFIED_DATE", nullable = false)
    private Instant modifiedDate;

    @PrePersist
    protected void initializeDates() {
        Instant now = Instant.now();
        if (createdDate == null) {
            createdDate = now;
        }
        modifiedDate = now;
    }

    @PreUpdate
    protected void updateModifiedDate() {
        modifiedDate = Instant.now();
    }
}
