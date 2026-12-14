package com.loglens.entity;

import java.time.Instant;
import javax.persistence.Column;
import javax.persistence.MappedSuperclass;
import javax.persistence.PrePersist;
import javax.persistence.PreUpdate;

/** Audit timestamps are UTC, matching Oracle TIMESTAMP(6) columns. */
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

    public Instant getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Instant createdDate) {
        this.createdDate = createdDate;
    }

    public Instant getModifiedDate() {
        return modifiedDate;
    }

    public void setModifiedDate(Instant modifiedDate) {
        this.modifiedDate = modifiedDate;
    }
}
