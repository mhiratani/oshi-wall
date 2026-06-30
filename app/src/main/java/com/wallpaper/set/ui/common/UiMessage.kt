package com.hilamalu.oshiwall.ui.common

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/**
 * UI に表示するメッセージを「文字列リソース ID + 引数」で表現する軽量データクラス。
 *
 * ViewModel / Manager 層は表示用文字列を直接持たず、この [UiMessage] を
 * 投げる。最終的にロケール解決を行うのは Composable 側（[asString] / [stringResource]）。
 *
 * 引数は `Int` / `Long` / `String` など Resources.getString が
 * `vararg Any` で受けられる型を想定。
 */
data class UiMessage(
    @StringRes val resId: Int,
    val args: List<Any> = emptyList()
) {
    /**
     * Composable の外（例: BroadcastReceiver, ViewModel から呼ばれる Toast など）
     * で文字列に解決する用。Context があれば Locale 解決済みの String を返す。
     */
    fun asString(context: Context): String =
        if (args.isEmpty()) context.getString(resId)
        else context.getString(resId, *args.toTypedArray())
}

/**
 * Composable 内から [UiMessage] を解決するヘルパー。
 */
@Composable
fun UiMessage.resolve(): String =
    if (args.isEmpty()) stringResource(resId)
    else stringResource(resId, *args.toTypedArray())
