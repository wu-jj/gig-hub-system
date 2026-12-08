package com.scxd.gig.purchase.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.math.BigDecimal;

/**
 * 采购物品明细。
 *
 * <p>明细随所属采购版本一并固化：版本提交后不提供任何修改或删除入口，
 * 重提生成新版本并保留旧版本全部明细。行序按 seq 保留。</p>
 */
@Getter
@Entity
@Table(name = "purchase_item")
public class PurchaseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String purchaseNo;

    /**
     * 行序，按申请提交的顺序保留。
     */
    @Column(nullable = false)
    private Integer seq;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 200)
    private String specification;

    /**
     * 数量必须为正数；小数精度与是否只允许整件见需求待确认项 Q-08。
     */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    @Column(length = 20)
    private String unit;

    @Column(nullable = false, length = 500)
    private String purpose;

    protected PurchaseItem() {
    }

    public static PurchaseItem of(String purchaseNo,
                                  Integer seq,
                                  String name,
                                  String specification,
                                  BigDecimal quantity,
                                  String unit,
                                  String purpose) {
        PurchaseItem item = new PurchaseItem();
        item.purchaseNo = purchaseNo;
        item.seq = seq;
        item.name = name;
        item.specification = specification;
        item.quantity = quantity;
        item.unit = unit;
        item.purpose = purpose;
        return item;
    }
}
