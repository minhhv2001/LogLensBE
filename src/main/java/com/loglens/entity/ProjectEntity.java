package com.loglens.entity;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

@Entity
@Table(name = "LL_PROJECT", uniqueConstraints = {
        @UniqueConstraint(name = "LL_PROJECT_CODE_UQ", columnNames = {"CODE_PROJECT"})
})
@SequenceGenerator(name = "LL_PROJECT_GEN", sequenceName = "LL_PROJECT_SEQ", allocationSize = 1)
public class ProjectEntity extends BaseEntity {

    /** ID tự tăng bằng sequence */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_PROJECT_GEN")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /** Mã dự án: HRM, KPI, AOM, EAM, GPG, TOPUP, FINANCEL, HOLA FOOD */
    @Column(name = "CODE_PROJECT", nullable = false, length = 50)
    private String codeProject;

    /** Tên dự án */
    @Column(name = "NAME_PROJECT", nullable = false, length = 500)
    private String nameProject;

    /** Trạng thái dự án: 0 - Ngừng sử dụng; 1 - Đang sử dụng */
    @Column(name = "STATUS", nullable = false, precision = 4, scale = 0)
    private Integer status = 1;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCodeProject() {
        return codeProject;
    }

    public void setCodeProject(String codeProject) {
        this.codeProject = codeProject;
    }

    public String getNameProject() {
        return nameProject;
    }

    public void setNameProject(String nameProject) {
        this.nameProject = nameProject;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
