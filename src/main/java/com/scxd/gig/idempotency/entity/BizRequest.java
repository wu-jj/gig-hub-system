package com.scxd.gig.idempotency.entity;

import com.scxd.gig.idempotency.IdempotentResult;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 写动作幂等登记。
 * (request_id, action) 唯一：同一客户端请求标识重试时命中已有记录，
 * 直接返回首次成功结果快照，不会产生第二条业务数据。
 */
@Getter
@Entity
@Table(name = "biz_request")
public class BizRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String requestId;

    @Column(nullable = false, length = 40)
    private String action;

    @Column(length = 32)
    private String businessNo;

    @Column(length = 4000)
    private String resultJson;

    private Long operatorId;

    private LocalDateTime createdTime;

    protected BizRequest() {
    }

    public static BizRequest of(String requestId, String action, Long operatorId, IdempotentResult result) {
        BizRequest record = new BizRequest();
        record.requestId = requestId;
        record.action = action;
        record.operatorId = operatorId;
        record.createdTime = TimeUtil.now();
        if (null != result) {
            record.complete(result);
        }
        return record;
    }

    /** 写入动作首次成功的业务编号和响应快照。 */
    public void complete(IdempotentResult result) {
        businessNo = result.businessNo();
        resultJson = JsonUtil.writeAsString(result);
    }
}
