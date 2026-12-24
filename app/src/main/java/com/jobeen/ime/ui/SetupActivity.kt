package com.jobeen.ime.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.R
import com.jobeen.ime.input.ImeInputMethodService

class SetupActivity : ImeActivity() {
    override val useEdgeToEdge = false

    private var isImeEnabled by mutableStateOf(false)
    private var isImeDefault by mutableStateOf(false)

    override fun onCreateBeforeContent(savedInstanceState: Bundle?) {
        checkImeStatus()
    }

    @Composable
    override fun Content() {
        SetupScreen(
            isImeEnabled = isImeEnabled,
            isImeDefault = isImeDefault,
            onOpenImeSettings = { openImeSettings() },
            onShowImePicker = { showImePicker() },
            onSkip = if (BuildConfig.DEBUG) {
                {
                    // 调试入口：三星不允许 adb 改默认输入法，SetupActivity 的
                    // 「进入设置」只能跳系统页；这里直接放行进主界面，避免
                    // 每次验证都被默认输入法卡死。仅 debug 构建可见。
                    setResult(RESULT_OK)
                    // CLEAR_TOP 回栈内主页，不在 Setup 之上再叠一层主页。
                    startActivity(
                        Intent(this@SetupActivity, MainActivity::class.java)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            ),
                    )
                    finish()
                }
            } else null,
            onFinish = {
                if (isImeEnabled && isImeDefault) {
                    setResult(RESULT_OK)
                    finish()
                } else {
                    // U-S5：未配置时按钮文案是“进入设置”，旧行为却返回
                    // RESULT_OK、直接送回主页——主 Activity 误以为向导
                    // 已完成。未配置时真正去系统输入法设置（与文案一致），
                    // 留在向导里；配好后按钮变“开始使用”，点按才返回 OK。
                    openImeSettings()
                }
            },
        )
    }

    override fun onResumeExtra() {
        checkImeStatus()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            checkImeStatus()
        }
    }

    private fun checkImeStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val ourComponent = ComponentName(this, ImeInputMethodService::class.java)

        isImeEnabled = imm.enabledInputMethodList.any {
            it.packageName == ourComponent.packageName && it.serviceName == ourComponent.className
        }

        val currentId =
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val ourId = ourComponent.flattenToShortString()
        isImeDefault = currentId == ourId
    }

    private fun openImeSettings() {
        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    }

    private fun showImePicker() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
    }
}

@Composable
private fun SetupScreen(
    isImeEnabled: Boolean,
    isImeDefault: Boolean,
    onSkip: (() -> Unit)? = null,
    onOpenImeSettings: () -> Unit,
    onShowImePicker: () -> Unit,
    onFinish: () -> Unit,
) {
    val isConfigured = isImeEnabled && isImeDefault

    // 液态玻璃：根 Surface 改透明，让 ImeActivity 的 PrismBackdrop 极光透出来。
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.app_name),
                style = com.jobeen.ime.ui.theme.prism.prismType.title1,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.ime_setup_description),
                style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(36.dp))

            SetupStatusCard(
                title = stringResource(R.string.enable_ime),
                description = stringResource(R.string.enable_ime_desc),
                isComplete = isImeEnabled,
                completeText = stringResource(R.string.enabled),
                incompleteText = stringResource(R.string.not_enabled),
                actionText = stringResource(R.string.go_to_settings),
                onAction = onOpenImeSettings,
            )

            Spacer(Modifier.height(12.dp))

            SetupStatusCard(
                title = stringResource(R.string.set_default_ime),
                description = stringResource(R.string.set_default_ime_desc),
                isComplete = isImeDefault,
                completeText = stringResource(R.string.is_default),
                incompleteText = stringResource(R.string.not_default),
                actionText = stringResource(R.string.select_ime),
                onAction = onShowImePicker,
            )

            Spacer(Modifier.height(32.dp))

            // P10：状态缩放用无回弹弹簧（原 MediumBouncy 阻尼比 0.5 会冲过终点再回摆）。
            // 外层这层是“是否已配置”的状态缩放（0.98↔1），内层 PrismWideButton
            // 自带的按压缩放（0.96）是按压反馈，两层目的不同，都保留，不叠加抵消。
            val buttonScale by animateFloatAsState(
                targetValue = if (isConfigured) 1f else 0.98f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "buttonScale",
            )

            // 2026-12-06：Material Button（surface 实色 + 阴影）→ 通栏玻璃/强调色按钮。
            // 已配置时用强调色实心（主行动），未配置时退回玻璃面（还是「进入设置」这一步）。
            com.jobeen.ime.ui.theme.prism.PrismWideButton(
                text = if (isConfigured) stringResource(R.string.start_using)
                else stringResource(R.string.enter_settings),
                onClick = onFinish,
                primary = isConfigured,
                modifier = Modifier
                    .fillMaxWidth()
                    .scale(buttonScale),
                height = 52.dp,
            )

            if (onSkip != null) {
                Spacer(Modifier.height(8.dp))
                com.jobeen.ime.ui.theme.prism.PrismTextButton(
                    text = "跳过（调试用）",
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SetupStatusCard(
    title: String,
    description: String,
    isComplete: Boolean,
    completeText: String,
    incompleteText: String,
    actionText: String,
    onAction: () -> Unit,
) {
    val successColor = MaterialTheme.colorScheme.primary
    val successContainer = MaterialTheme.colorScheme.primaryContainer

    // P8：颜色变化不用弹簧（颜色／透明度看不出弹簧与缓动的区别）：
    // 改 tween 180ms＋EaseOutCubic，与开关轨道同档（原 MediumBouncy 弹簧）。
    val iconColor by animateColorAsState(
        targetValue = if (isComplete) successColor else MaterialTheme.colorScheme.error,
        animationSpec = tween(
            durationMillis = 180,
            easing = com.jobeen.ime.ui.theme.prism.PrismMotion.EaseOutCubic,
        ),
        label = "iconColor",
    )

    // 2026-12-06：Material 半透明实色卡 → 玻璃卡（背后极光透进来），
    // 完成态用 successContainer 着色，与其余页面的分组卡同一套材质。
    com.jobeen.ime.ui.theme.prism.PrismCard(
        style = com.jobeen.ime.ui.theme.prism.GlassStyle.regular(
            com.jobeen.ime.ui.theme.prism.prismColors.isDark,
        ).copy(
            tint = if (isComplete) {
                successContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (isComplete) Icons.Default.CheckCircle
                    else Icons.Default.Warning,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        style = com.jobeen.ime.ui.theme.prism.prismType.headline,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (isComplete) completeText else incompleteText,
                        style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                        color = iconColor,
                        fontWeight = if (isComplete) FontWeight.Medium else FontWeight.Normal,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            com.jobeen.ime.ui.theme.prism.PrismHairline()

            Spacer(Modifier.height(10.dp))

            Text(
                description,
                style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!isComplete) {
                Spacer(Modifier.height(14.dp))
                // 2026-12-06：Material Button（surfaceVariant 实色 + 阴影）→ 玻璃面按钮，
                // 文字保留错误色（这是「未完成」状态下的引导动作）。
                com.jobeen.ime.ui.theme.prism.PrismWideButton(
                    text = actionText,
                    onClick = onAction,
                    primary = false,
                    contentColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp,
                )
            }
        }
    }
}
