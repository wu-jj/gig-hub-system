package com.scxd.gig.order.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(name = "order_info")
public class OrderInfo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private Long orderId;
    private String orderNo;
    private String assignType; //分配类型 DESIGNATED:指定,RANDOM:随机
    private String orderType;
    private Long factoryId; //工厂ID
    private Long workshopId; //车间ID
    private String status;
    private Long acceptedId; //接单人ID
    private String remark;
    private Boolean fixtureReady; //准备工作是否完成
    private LocalDateTime finishTime;
    private String fixtureImage; //准备工作图片
    @Column(updatable = false)
    private String createdBy;
    @Column(updatable = false, insertable = false)
    private LocalDateTime createdTime;
    @Column(updatable = false)
    private String updatedBy;
    @Column(updatable = false, insertable = false)
    private LocalDateTime updatedTime;
}
