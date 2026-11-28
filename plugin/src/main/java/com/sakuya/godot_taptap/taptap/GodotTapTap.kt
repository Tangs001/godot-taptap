package com.sakuya.godot_taptap.taptap

import android.app.Activity
import android.util.Log
import com.taptap.sdk.compliance.option.TapTapComplianceOptions
import com.taptap.sdk.core.TapTapRegion
import com.taptap.sdk.core.TapTapSdk
import com.taptap.sdk.core.TapTapSdkOptions
import com.taptap.sdk.kit.internal.callback.TapTapCallback
import com.taptap.sdk.kit.internal.exception.TapTapException
import com.taptap.sdk.login.Scopes
import com.taptap.sdk.login.AccessToken
import com.taptap.sdk.login.TapTapAccount
import com.taptap.sdk.login.TapTapLogin
import org.json.JSONObject

class GodotTapTap(
    private val clientId: String,
    private val clientToken: String,
    private val region: String,
    private val enableLog: Boolean
) {

    companion object {
        private const val TAG = "GodotTapTapSDK"
        const val LOGIN_SUCCESS = 200
        const val LOGIN_FAILED = 400
        const val LOGIN_CANCELLED = 499

        inline fun build(block: Builder.() -> Unit) = Builder().apply(block).build()
    }

    class Builder {
        var clientId: String = ""
        var clientToken: String = ""
        var region: String = "CN"
        var enableLog: Boolean = false

        fun build() = GodotTapTap(clientId, clientToken, region, enableLog)
    }

    fun initialize(activity: Activity, onInitialized: () -> Unit) {
        if (clientId.isBlank() || clientToken.isBlank()) {
            Log.e(TAG, "Client ID and Client Token are required to initialize TapSDK")
            return
        }

        activity.runOnUiThread {
            TapTapSdk.init(
                context = activity,
                sdkOptions = TapTapSdkOptions(
                    clientId = clientId,
                    clientToken = clientToken,
                    region = parseRegion(region),
                    enableLog = enableLog
                ),
                options = arrayOf(
                    TapTapComplianceOptions(
                        showSwitchAccount = true,
                        // 必须为 true 才能通过 TapTapCompliance.getAgeRange() 拿到年龄段；
                        // 代价是 Tap 实名会走一次用户主动授权（false 是静默授权但永远拿不到年龄）。
                        useAgeRange = true
                    )
                )
            )
            onInitialized()
        }
    }

    fun isLogin(): Boolean = TapTapLogin.getCurrentTapAccount() != null

    fun login(activity: Activity, onResult: (Int, String) -> Unit) {
        val scopes = arrayOf(Scopes.SCOPE_PUBLIC_PROFILE)
        TapTapLogin.loginWithScopes(activity, scopes, object : TapTapCallback<TapTapAccount> {
            override fun onSuccess(result: TapTapAccount) {
                onResult(LOGIN_SUCCESS, accountToJson(result))
            }

            override fun onFail(exception: TapTapException) {
                Log.e(TAG, "TapTap login failed", exception)
                onResult(LOGIN_FAILED, "")
            }

            override fun onCancel() {
                onResult(LOGIN_CANCELLED, "")
            }
        })
    }

    fun getCurrentProfile(): String? {
        return TapTapLogin.getCurrentTapAccount()?.let(::accountToJson)
    }

    fun getCurrentOpenId(): String? = TapTapLogin.getCurrentTapAccount()?.openId

    /**
     * 单独取 AccessToken 的 JSON。给那些只拿到登录回调、但回调里没有
     * accessToken 的宿主补一次读取用。
     */
    fun getCurrentAccessToken(): String? =
        TapTapLogin.getCurrentTapAccount()?.accessToken?.let { accessTokenToJson(it).toString() }

    fun logOut() {
        TapTapLogin.logout()
    }

    private fun accountToJson(account: TapTapAccount): String {
        val json = JSONObject()
            .put("openId", account.openId)
            .put("unionId", account.unionId)

        // 这两个字段 SDK 里是可空的，显式声明成 String? 再兜底，避免非空/可空的推断差异
        val name: String? = account.name
        val avatar: String? = account.avatar
        json.put("name", name ?: "")
        json.put("avatar", avatar ?: "")

        // 服务端校验 TapTap 身份必须用 kid + macKey 做 HMAC-SHA1 签算，
        // 这两个值不暴露出来，服务端就只能盲信客户端上报的 openId。
        val token: AccessToken? = account.accessToken
        if (token != null) {
            json.put("accessToken", accessTokenToJson(token))
        }
        return json.toString()
    }

    private fun accessTokenToJson(token: AccessToken): JSONObject {
        return JSONObject()
            .put("kid", token.kid)
            .put("macKey", token.macKey)
            .put("macAlgorithm", token.macAlgorithm)
            .put("tokenType", token.tokenType)
    }

    private fun parseRegion(value: String): Int {
        return if (value.equals("GLOBAL", ignoreCase = true)) {
            TapTapRegion.GLOBAL
        } else {
            TapTapRegion.CN
        }
    }
}
