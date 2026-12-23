package com.scxd.gig.exception;

/**
 * 附件写入对象存储失败。客户端可保留原照片和记录号，等待服务恢复后补传。
 * 底层错误仅供服务端排查，不向客户端返回存储配置或异常详情。
 */
public class StorageWriteException extends ServiceException {

    public StorageWriteException() {
        super("附件上传失败，请稍后重试");
    }
}
