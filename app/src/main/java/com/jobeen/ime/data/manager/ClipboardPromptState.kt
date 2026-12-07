// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

/**
 * 剪贴板提示条状态（重点候选 8-5，纯持有者）：
 *
 * 键盘收起时监听仍在（见 ImeInputMethodService.onWindowHidden），
 * 新剪贴板文本到达即更新；提示条显示 [displayText]（验证码优先，
 * 否则最新剪贴板文本；皆空时提示条隐藏）。
 *
 * 隐私：本持有者只存内存，不写日志、不写磁盘；验证码只作提示用，
 * 抽取失败／误抽取均不回写剪贴板历史（历史写入与此无关）。
 */
class ClipboardPromptState {

    var latestText: String? = null
        private set

    var latestCode: String? = null
        private set

    /** 短信接收器写回的码（上游 双层过期：提示 3 分钟）：优先于剪贴板码显示。 */
    var smsCode: String? = null
        private set

    /**
     * 本条剪贴板文本的首要实体（上游 多实体提取，见
     * [ClipboardSmartExtractor]）：双胶囊的实体胶囊用它；无实体、
     * 实体即全文、或短信码独占提示条时，提示条只画单 pill。
     * 短信码清除时不碰它（剪贴板实体仍可接力显示）。
     */
    var primaryEntity: SmartClipExtraction? = null
        private set

    val displayText: String? get() = smsCode ?: latestCode ?: latestText

    /**
     * 本条文本的提示显示（接线轮 R4）：提示态跟踪的正是本条
     * 文本时取验证码优先的 displayText，否则用本条原文——
     * 避免提示态滞后时把旧验证码贴到新文本上。
     * 短信码在提示期内优先显示（它是时效性最强的提示）。
     */
    fun displayTextFor(text: String): String =
        displayText.takeIf { latestText == text || smsCode == text } ?: text

    /**
     * 本条文本的实体胶囊（双胶囊用）：短信码独占提示条时返回 null
     * （短信路优先，剪贴板实体不重复出）；提示态跟踪的不是本条时
     * 返回 null；实体即全文时返回 null（单 pill 就够了）。
     */
    fun entityFor(text: String): SmartClipExtraction? {
        if (smsCode != null) return null
        if (latestText != text) return null
        val entity = primaryEntity ?: return null
        if (entity.extractedValue == text.trim()) return null
        return entity
    }

    fun onClipboardText(text: String) {
        latestText = text
        latestCode = VerificationCodeExtractor.extract(text)
        primaryEntity = ClipboardSmartExtractor.extractPrimary(text)
    }

    /** 短信接收器写回的码：提示态只跟踪它（原文是码本身，无需再抽取）。 */
    fun onSmsCode(code: String) {
        smsCode = code
        latestText = code
        latestCode = code
    }

    /** 只清短信码（3 分钟提示到期／已提交／已过期）：不碰更新的剪贴板文本。 */
    fun clearSmsCode() {
        val code = smsCode ?: return
        smsCode = null
        if (latestCode == code) latestCode = null
        if (latestText == code) latestText = null
    }

    fun clear() {
        latestText = null
        latestCode = null
        smsCode = null
        primaryEntity = null
    }
}
