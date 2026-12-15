package com.loglens.oracle.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "LL_PROJECT", uniqueConstraints = {
        @UniqueConstraint(name = "LL_PROJECT_CODE_UQ", columnNames = {"CODE_PROJECT", "ENVIRONMENT"})
})
public class LlProject extends BaseEntity {

    /**
     * ID tự tăng bằng sequence
     */
    @Id
    @SequenceGenerator(name = "LL_PROJECT_SEQ", sequenceName = "LL_PROJECT_SEQ", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_PROJECT_SEQ")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /**
     * Mã dự án: HRM, AOM, KPI, EAM, GPG, HOLARETAIL, FINANCE, ITOPUP
     */
    @Column(name = "CODE_PROJECT", nullable = false, length = 50)
    private String codeProject;

    /**
     * Môi trường đăng ký của dự án: TEST, STAGING, PRODUCTION.
     */
    @Column(name = "ENVIRONMENT", nullable = false, length = 50)
    private String environment = "TEST";

    /**
     * Tên dự án
     */
    @Column(name = "NAME_PROJECT", nullable = false, length = 500)
    private String nameProject;

    /**
     * Trạng thái dự án: 0 - Ngừng sử dụng; 1 - Đang sử dụng
     */
    @Column(name = "STATUS", nullable = false, precision = 4, scale = 0)
    private Integer status = 1;
}
