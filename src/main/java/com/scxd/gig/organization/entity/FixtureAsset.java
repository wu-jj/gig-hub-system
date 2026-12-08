package com.scxd.gig.organization.entity;

import com.scxd.gig.organization.enums.AssetStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 检具台账。
 * 检具维修与设备维修复用同一状态机，区别只在报修对象类型。
 */
@Getter
@Setter
@Entity
@Table(name = "fixture_asset")
public class FixtureAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long factoryId;

    @Column(nullable = false)
    private Long workshopId;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(nullable = false, length = 100)
    private String name;

    /**
     * 所在工位，检具报修与照片水印使用。
     */
    @Column(length = 100)
    private String station;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AssetStatus status = AssetStatus.ENABLED;

    @Column(updatable = false)
    private Long createdBy;

    @Column(updatable = false)
    private LocalDateTime createdTime;

    private Long updatedBy;

    private LocalDateTime updatedTime;
}
