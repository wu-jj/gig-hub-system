package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/**
 * 后端统一响应包装 Response<T> = { code, message, data }。
 * code 为 200 才算成功；400 业务失败、401 未认证、403 无权限、409 状态或版本冲突。
 */
@Serializable
data class ApiEnvelope<T>(
    val code: Int = 0,
    val message: String? = null,
    val data: T? = null
)

/**
 * 后端分页请求体 Request<T> = { body, page, size }，page 从 1 开始。
 */
@Serializable
data class PageQuery<T>(
    val body: T,
    val page: Int,
    val size: Int
)

/**
 * Spring Data Page 的对外形态。number 为从 0 开始的页序号。
 */
@Serializable
data class PageResult<T>(
    val content: List<T> = emptyList(),
    val totalElements: Long = 0,
    val totalPages: Int = 0,
    val number: Int = 0,
    val size: Int = 0,
    val first: Boolean = true,
    val last: Boolean = true,
    val numberOfElements: Int = 0,
    val empty: Boolean = true
)

/** 无请求体的动作（登出、消息已读回执等）占位。 */
@Serializable
class EmptyBody
