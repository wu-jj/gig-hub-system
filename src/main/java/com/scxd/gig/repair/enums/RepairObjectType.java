package com.scxd.gig.repair.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 维修对象类型。
 * 设备与检具复用同一套维修状态机，区别只在报修对象与水印内容。
 */
public enum RepairObjectType {

    /**
     * 设备：关联本车间机台，机台号作为照片水印内容
     */
    EQUIPMENT,

    /**
     * 检具：填写名称、编号与所在工位，工位作为照片水印内容
     */
    FIXTURE;

    public static RepairObjectType of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("维修对象类型不能为空");
        }
        String normalized = value.trim();
        for (RepairObjectType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的维修对象类型【%s】", value));
    }
}
