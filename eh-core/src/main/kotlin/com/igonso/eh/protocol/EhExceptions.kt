package com.igonso.eh.protocol

open class EhException(message: String, cause: Throwable? = null) : Exception(message, cause)

class EhSadPandaException(
    message: String = "ExHentai 返回空页面（Sad Panda）：请检查登录 Cookie 与 igneous 权限",
) : EhException(message)

class EhIpBannedException(
    message: String,
) : EhException(message)

class EhRateLimitException(
    message: String = "请求过于频繁，请稍候几秒后再试",
) : EhException(message)

class EhQuotaExceededException(
    message: String = "当前 IP 或账号已触达 E-Hentai 图片配额上限 (509)",
) : EhException(message)

class EhShowkeyExpiredException(
    message: String = "showkey 已过期，需要重新拉取单页 HTML 刷新",
) : EhException(message)

class EhHttpException(
    val code: Int,
    message: String = "HTTP $code",
) : EhException(message)

class EhOriginGpRequiredException(
    message: String = "官方源站原图当前需要 GP（高峰期或旧画廊），已自动跳过原图兜底",
) : EhException(message)
