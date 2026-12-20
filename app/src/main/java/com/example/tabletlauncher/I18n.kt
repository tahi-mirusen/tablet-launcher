package com.example.tabletlauncher

import android.content.Context

/**
 * サーバー側（通知・チャンネル名等）の多言語化。
 * キーは日本語テンプレート（{0},{1}... が引数プレースホルダ）。
 * Prefs.lang() の言語に応じて翻訳テンプレートを返す。
 */
object I18n {

    private class L(val en: String, val zh: String, val ko: String, val ru: String)

    private val STR = mapOf(
        // --- 共通 ---
        "、" to L(", ", "、", ", ", ", "),
        "震度{0}" to L("Intensity {0}", "震度{0}", "진도 {0}", "Интенсивность {0}"),
        "最大{0}" to L("Max {0}", "最大{0}", "최대 {0}", "Макс. {0}"),
        "最大震度{0}" to L("Max intensity {0}", "最大震度{0}", "최대 진도 {0}", "Макс. интенсивность {0}"),
        "最大予測{0}" to L("Max forecast {0}", "预计最大{0}", "예상 최대 {0}", "Прогноз макс. {0}"),
        "({0} 発生)" to L("(occurred {0})", "（{0} 发生）", "({0} 발생)", "(произошло {0})"),
        "（{0}）" to L("({0})", "（{0}）", "({0})", "({0})"),

        // --- 地震通知タイトル ---
        "地震速報" to L("Earthquake Bulletin", "地震速报", "지진 속보", "Сводки о землетрясениях"),
        "地震情報" to L("Earthquake Info", "地震信息", "지진 정보", "Информация о землетрясении"),
        "地震速報 — {0}" to L("Earthquake Bulletin — {0}", "地震速报 — {0}", "지진 속보 — {0}", "Сводка о землетрясении — {0}"),
        "地震情報 — {0}" to L("Earthquake Info — {0}", "地震信息 — {0}", "지진 정보 — {0}", "Информация о землетрясении — {0}"),
        "緊急地震速報" to L("EEW (Earthquake Early Warning)", "紧急地震速报", "긴급 지진 속보(EEW)", "Экстренное оповещение о землетрясении (EEW)"),
        "緊急地震速報 — {0}" to L("EEW — {0}", "紧急地震速报 — {0}", "긴급 지진 속보 — {0}", "EEW — {0}"),
        "緊急地震速報 取消" to L("EEW Cancelled", "紧急地震速报 取消", "긴급 지진 속보 취소", "EEW отменено"),
        "{0} のEEWが取消されました" to L("EEW for {0} has been cancelled", "{0} 的EEW已取消", "{0}의 EEW가 취소되었습니다", "EEW для {0} отменено"),

        // --- 地震通知本文 ---
        "{0} 最大{1} を検知{2}" to L("{0} max {1} detected{2}", "检测到{0} 最大{1}{2}", "{0} 최대 {1} 검지{2}", "Обнаружено: {0}, макс. {1}{2}"),
        "{0} ほか" to L("{0} and others", "{0} 等", "{0} 외", "{0} и др."),
        "【大津波警報】" to L("[Major Tsunami Warning]", "【大海啸警报】", "[대쓰나미 경보]", "[Сильное предупреждение о цунами]"),
        "津波警報・注意報" to L("Tsunami Warning/Advisory", "海啸警报・注意报", "쓰나미 경보·주의보", "Предупреждение/совет о цунами"),
        "津波予報 解除" to L("Tsunami Advisory Lifted", "海啸预报 解除", "쓰나미 예보 해제", "Предупреждение о цунами снято"),
        "津波予報・注意報が解除されました" to L("Tsunami warnings and advisories have been lifted", "海啸预报・注意报已解除", "쓰나미 예보·주의보가 해제되었습니다", "Предупреждения и советы о цунами сняты"),

        // --- 通知チャンネル ---
        "震度1以上の地震を検知したときに通知" to L("Notify when an earthquake of intensity 1+ is detected", "检测到震度1以上地震时通知", "진도 1 이상 지진 검지 시 알림", "Уведомлять при землетрясении интенсивностью 1+"),
        "EEW発表時の警報" to L("Alarm on EEW announcements", "EEW发布时的警报", "EEW 발표 시 경보", "Сигнал при объявлении EEW"),

        // --- テスト通知 ---
        "地震速報テスト" to L("Earthquake Bulletin Test", "地震速报测试", "지진 속보 테스트", "Тест сводки о землетрясении"),
        "震度1以上の地震を検知するとこのように通知されます（テスト）" to L("This is how a notification looks when an earthquake of intensity 1+ is detected (test)", "检测到震度1以上地震时会显示这样的通知（测试）", "진도 1 이상 지진 검지 시 이렇게 알림이 표시됩니다(테스트)", "Так выглядит уведомление при землетрясении интенсивностью 1+ (тест)"),
        "緊急地震速報 — 震度7（テスト）" to L("EEW — Intensity 7 (test)", "紧急地震速报 — 震度7（测试）", "긴급 지진 속보 — 진도 7(테스트)", "EEW — Интенсивность 7 (тест)"),
        "テスト：対象地域のEEW発表時はこの警報＋アラーム音が鳴ります" to L("Test: this alert + alarm sound plays when an EEW is issued for your region", "测试：目标地区发布EEW时会响起此警报＋警报音", "테스트: 대상 지역에 EEW가 발표되면 이 경보+알람음이 울립니다", "Тест: этот сигнал и звук будильника сработают при EEW для вашего региона"),
        "緊急地震速報。{0}で最大震度{1}の強い揺れが予想されます。" to L("Earthquake early warning. Strong shaking of up to intensity {1} is forecast for {0}.", "紧急地震速报。预计{0}将有最大震度{1}的强烈晃动。", "긴급 지진 속보. {0}에서 최대 진도 {1}의 강한 흔들림이 예상됩니다.", "Экстренное оповещение о землетрясении. В районе {0} ожидаются сильные толчки интенсивностью до {1}."),
        "緊急地震速報。全国で最大震度7の強い揺れが予想されます。（テスト）" to L("Earthquake early warning. Strong shaking of up to intensity 7 is forecast nationwide. (test)", "紧急地震速报。预计全国将有最大震度7的强烈晃动。（测试）", "긴급 지진 속보. 전국에서 최대 진도 7의 강한 흔들림이 예상됩니다.(테스트)", "Экстренное оповещение о землетрясении. По всей стране ожидаются сильные толчки интенсивностью до 7. (тест)"),
        "地震情報。{0}で最大震度{1}を観測しました。" to L("Earthquake info. Maximum intensity {1} observed in {0}.", "地震信息。{0}观测到最大震度{1}。", "지진 정보. {0}에서 최대 진도 {1} 관측.", "Информация о землетрясении. В районе {0} зафиксирована максимальная интенсивность {1}."),

        // --- 初期設定ブロック画面 ---
        "初期セットアップが必要です" to L("Initial setup required", "需要初始设置", "초기 설정이 필요합니다", "Требуется начальная настройка"),
        "このSevTabOSデバイスはまだセットアップされていません。" to L("This SevTabOS device has not been set up yet.", "此SevTabOS设备尚未完成设置。", "이 SevTabOS 기기는 아직 설정되지 않았습니다.", "Это устройство SevTabOS ещё не настроено."),
        "セットアップは公式サイトの手順に従って行います。" to L("Setup follows the instructions on the official site.", "请按照官方网站的步骤进行设置。", "설정은 공식 사이트의 절차에 따라 진행합니다.", "Настройка выполняется по инструкции с официального сайта."),
        "セットアップを開始" to L("Start setup", "开始设置", "설정 시작", "Начать настройку"),

        // --- テキスト受信 ---
        "テキスト受信" to L("Text Received", "文本接收", "텍스트 수신", "Текст получен"),

        // --- バッテリー ---
        "バッテリー" to L("Battery", "电池", "배터리", "Батарея"),
        "充電量のお知らせ" to L("Charging notifications", "电量通知", "충전량 알림", "Уведомления о заряде"),
        "バッテリー {0}%" to L("Battery {0}%", "电池 {0}%", "배터리 {0}%", "Батарея {0}%"),
        "充電上限の目安に達しました。充電器を抜くことをおすすめします" to L("Reached the recommended charge limit. Consider unplugging the charger", "已达到建议充电上限。建议拔掉充电器", "권장 충전 한도에 도달했습니다. 충전기를 뽑는 것을 권장합니다", "Достигнут рекомендуемый предел заряда. Рекомендуется отключить зарядное устройство"),
    )

    /** 震度の段階表記を言語に合わせる（5弱→5- / 5약 等） */
    fun scaleWord(ctx: Context, maxi: String): String {
        val lang = Prefs.lang(ctx)
        if (lang == "ja" || lang == "zh") return maxi
        return when (lang) {
            "ko" -> when (maxi) {
                "5弱" -> "5약"; "5強" -> "5강"; "6弱" -> "6약"; "6強" -> "6강"; else -> maxi
            }
            else -> when (maxi) { // en, ru
                "5弱" -> "5-"; "5強" -> "5+"; "6弱" -> "6-"; "6強" -> "6+"; else -> maxi
            }
        }
    }

    /** 「震度◯」全体を言語に合わせる */
    fun intensity(ctx: Context, maxi: String): String {
        return tf(ctx, "震度{0}", scaleWord(ctx, maxi))
    }

    /** キー（日本語）に対応する翻訳文字列を返す。未登録ならキーそのまま */
    fun t(ctx: Context, ja: String): String {
        val lang = Prefs.lang(ctx)
        if (lang == "ja") return ja
        val l = STR[ja] ?: return ja
        return when (lang) {
            "en" -> l.en
            "zh" -> l.zh
            "ko" -> l.ko
            "ru" -> l.ru
            else -> ja
        }
    }

    /** テンプレート文字列の {0},{1}... を引数で置換して返す */
    fun tf(ctx: Context, jaFmt: String, vararg args: Any?): String {
        var out = t(ctx, jaFmt)
        args.forEachIndexed { i, a ->
            out = out.replace("{$i}", a?.toString() ?: "")
        }
        return out
    }
}
