// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.skin.symbol

/**
 * 符号栏类型记忆存储（重点候选 8-6）：
 * 类型记住、打开态不记住——类型经本接口持久化（接线层注入
 * 偏好实现），打开态只存在于 SymbolBarState 实例内。
 */
interface SymbolBarTypeStore {
    fun load(): String?
    fun save(type: String?)
}

/** 内存实现（默认；接线层可替换为偏好实现以跨进程记住类型）。 */
class InMemorySymbolBarTypeStore : SymbolBarTypeStore {
    private var stored: String? = null
    override fun load(): String? = stored
    override fun save(type: String?) {
        stored = type
    }
}

/**
 * 符号栏状态：每次新建实例时打开态恒为关闭（不记住），类型从
 * 存储恢复（记住）；切换类型即写存储。
 */
class SymbolBarState(
    private val store: SymbolBarTypeStore = InMemorySymbolBarTypeStore(),
) {
    var currentType: String? = store.load()
        private set

    var isOpen: Boolean = false
        private set

    fun open() {
        isOpen = true
    }

    fun close() {
        isOpen = false
    }

    fun switchType(type: String) {
        currentType = type
        store.save(type)
    }
}
