package com.scxd.gig.storage;

import com.scxd.gig.exception.ServiceException;

import java.io.InputStream;
import java.time.Duration;

/**
 * 未启用对象存储时的占位实现。
 * 明确报错而不是静默降级到本地磁盘，避免照片落到未受控的位置。
 */
public class DisabledObjectStorage implements ObjectStorage {

    private static final String MESSAGE = "对象存储未启用，附件上传与下载不可用，请联系管理员配置 MinIO";

    @Override
    public StoredObject put(String objectKey, InputStream input, long size, String contentType) {
        throw new ServiceException(MESSAGE);
    }

    @Override
    public InputStream read(String objectKey) {
        throw new ServiceException(MESSAGE);
    }

    @Override
    public String presignedDownloadUrl(String objectKey, Duration expiry) {
        throw new ServiceException(MESSAGE);
    }

    @Override
    public boolean exists(String objectKey) {
        return false;
    }

    @Override
    public void ensureBucket() {
        throw new ServiceException(MESSAGE);
    }
}
