// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel

/**
 * 有界通道的有序补投门：通道满时控制类条目转异步补投等待空位，
 * 补投在飞期间后续条目一律排进同一补投队列，不得在消费者腾出
 * 空位后靠 trySend 超车先到者。补投协程的启动顺序即投递顺序
 * （启动在锁内完成，调用方须给单并发调度器保证补投串行执行）。
 * 易变类（droppable）满时自丢，补投在飞时同样自丢、不排队。
 * 通道已关或补投失败时调 [onDrop]，条目不静默消失。
 */
internal class OrderedResendGate<T>(
    private val channel: Channel<T>,
    private val launch: (suspend () -> Unit) -> Unit,
    private val onDrop: (T) -> Unit = {},
) {
    private val lock = Any()
    private var pendingResends = 0

    /** 在飞补投数（测试可读）。 */
    internal val pendingCount: Int get() = synchronized(lock) { pendingResends }

    /**
     * 投递一条：直投成功或已排进补投队列返回 true；易变类被丢、
     * 通道已关返回 false（后者同时调 [onDrop]）。
     */
    fun offer(item: T, droppable: Boolean = false): Boolean {
        synchronized(lock) {
            if (channel.isClosedForSend) {
                onDrop(item)
                return false
            }
            if (pendingResends == 0 && channel.trySend(item).isSuccess) return true
            if (droppable) return false
            pendingResends++
            launch {
                try {
                    channel.send(item)
                } catch (e: CancellationException) {
                    onDrop(item)
                    throw e
                } catch (e: Exception) {
                    onDrop(item)
                } finally {
                    synchronized(lock) { pendingResends-- }
                }
            }
            return true
        }
    }
}
