// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R

/**
 * 自定义符号栏设置页（施工单 11 K3）：
 * 编辑区已抽成 SymbolBarSection，与键盘布局页末尾的“符号栏”区共用
 * 同一份实现（存取、逐行改字、新增／保存全在那边；拖拽排序已删）。
 * 本页暂保留（入口下线由协调员集中做，不在本文件删）；
 * 独立页与 Activity、目录项的删除见施工单 11 K3，报协调员集中处理。
 */
@Composable
fun SymbolBarSettingsScreen(onBack: () -> Unit) {
    SettingsPageLazyScaffold(
        title = stringResource(R.string.symbol_bar_title),
        onBack = onBack,
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                SymbolBarSection()
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}
