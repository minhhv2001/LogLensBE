package com.loglens.oracle.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.IdClass;
import javax.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * Small retry receipt; many source events can point to one stored exception/AI job. No exception CLOB here.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "LL_INGEST_RECEIPT")
@IdClass(LlIngestReceipt.Key.class)
public class LlIngestReceipt {
    @Id
    @Column(name = "ID_PROJECT", nullable = false, precision = 11, scale = 0)
    private Long idProject;
    @Id
    @Column(name = "CODE_EVENT", nullable = false, length = 255)
    private String codeEvent;
    @Column(name = "ID_LOG", nullable = false, precision = 11, scale = 0)
    private Long idLog;
    @Column(name = "KEY_HASH", nullable = false, length = 64)
    private String keyHash;
    @Column(name = "OCCURRED_DATE", nullable = false)
    private Instant occurredDate;
    @Column(name = "RECEIVED_DATE", nullable = false)
    private Instant receivedDate;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private static final long serialVersionUID = 1L;
        private Long idProject;
        private String codeEvent;

        @Override
        public boolean equals(Object value) {
            if (this == value) return true;
            if (!(value instanceof Key)) return false;
            Key other = (Key) value;
            return Objects.equals(idProject, other.idProject) && Objects.equals(codeEvent, other.codeEvent);
        }

        @Override
        public int hashCode() {
            return Objects.hash(idProject, codeEvent);
        }
    }
}
