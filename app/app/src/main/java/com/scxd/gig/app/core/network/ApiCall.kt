package com.scxd.gig.app.core.network

import com.scxd.gig.app.data.model.ApiEnvelope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import java.io.IOException

private val errorJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * 调用返回业务数据的接口。
 * 只有 HTTP 成功且业务码为 200 才算成功；HTTP 200 但业务码非 200 同样按失败处理。
 */
suspend fun <T : Any> apiData(block: suspend () -> Response<ApiEnvelope<T>>): Result<T> {
    return try {
        val response = block()
        val body = response.body()
        when {
            !response.isSuccessful -> Result.failure(ApiException(response.code(), errorMessage(response)))
            body == null -> Result.failure(ApiException(400, "服务端未返回内容"))
            body.code != 200 -> Result.failure(ApiException(body.code, body.message ?: "请求失败"))
            body.data != null -> Result.success(body.data)
            else -> Result.failure(ApiException(400, body.message ?: "服务端未返回数据"))
        }
    } catch (e: IOException) {
        Result.failure(ApiException(0, "网络异常，请检查网络后重试", e))
    } catch (e: ApiException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ApiException(0, e.message ?: "请求失败", e))
    }
}

/**
 * 调用不返回业务数据的接口（登出、已读回执等）。
 * 后端 Response.success() 的 data 为 null，这里只校验状态与业务码。
 */
suspend fun <T> apiEmpty(block: suspend () -> Response<ApiEnvelope<T>>): Result<Unit> {
    return try {
        val response = block()
        val body = response.body()
        when {
            !response.isSuccessful -> Result.failure(ApiException(response.code(), errorMessage(response)))
            body == null -> Result.failure(ApiException(400, "服务端未返回内容"))
            body.code != 200 -> Result.failure(ApiException(body.code, body.message ?: "请求失败"))
            else -> Result.success(Unit)
        }
    } catch (e: IOException) {
        Result.failure(ApiException(0, "网络异常，请检查网络后重试", e))
    } catch (e: ApiException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ApiException(0, e.message ?: "请求失败", e))
    }
}

/** 优先取后端错误体里的 message，取不到时按状态码给默认说明。 */
private fun errorMessage(response: Response<*>): String {
    val raw = runCatching { response.errorBody()?.string() }.getOrNull()
    if (!raw.isNullOrBlank()) {
        val parsed = runCatching {
            errorJson.decodeFromString(ApiEnvelope.serializer(JsonElement.serializer()), raw)
        }.getOrNull()
        val message = parsed?.message
        if (!message.isNullOrBlank()) return message
    }
    return when (response.code()) {
        401 -> "登录已失效，请重新登录"
        403 -> "无权限执行该操作"
        409 -> "业务状态或版本已变更，请刷新后重试"
        413 -> "文件超出服务端允许的大小"
        else -> "请求失败（${response.code()}）"
    }
}
