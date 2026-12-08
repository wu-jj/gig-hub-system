package com.scxd.gig.idempotency;

/**
 * 可幂等登记的业务结果。
 * 写动作的返回值实现本接口，幂等服务据此记录业务单号，
 * 重复提交时直接返回首次成功结果而不重复执行动作。
 */
public interface IdempotentResult {

    /**
     * 本次动作对应的业务单号。
     */
    String businessNo();
}
