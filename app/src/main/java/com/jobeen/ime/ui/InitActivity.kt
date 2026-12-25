package com.jobeen.ime.ui

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.ImeApplication
import com.jobeen.ime.R

class InitActivity : ImeActivity() {
    @Composable
    override fun Content() {
        val app = ImeApplication.getInstance()

        val initState by app.state.collectAsStateWithLifecycle()
        // 失败原因（AppStartup 写入）：有值时直接显示在本页，避免无声转圈。
        val startupError = app.startupError
        // 安装包自检：resource.zip 是否随包（漏跑 build-resource.sh 的包会缺）
        val hasResAsset = remember {
            runCatching { app.assets.open("resource.zip").close() }.isSuccess
        }

        // 应-O8：初始化失败/超时态。AppState 只有
        // Starting/ResourcePreparing/EngineStarting/Finished 四态、
        // 且 AppStartup 各步失败只记日志不置失败态（失败与挂起在
        // 本页都只表现为 Finished 永不到达），故本页内唯一可观测
        // 的失败信号就是超时：Finished 在时限内未到达即进超时态，
        // 不再永久转圈。超时只改本页显示，绝不取消后台初始化：
        // 超时后后台若完成，Finished 分支仍会 finish 本页；超时
        // 本身不杀部署、不动引擎状态。
        // U-M6：超时计时必须跨重建——旧代码用 remember，旋转即重计
        // 30 分钟；改记本轮超时的起始 elapsedRealtime
        //（rememberSaveable），重建后只等剩余时间；重试重设计时起点。
        var timedOut by rememberSaveable { mutableStateOf(false) }
        var timeoutAttempt by rememberSaveable { mutableIntStateOf(0) }
        var timeoutStartMs by rememberSaveable {
            mutableLongStateOf(SystemClock.elapsedRealtime())
        }
        LaunchedEffect(timeoutAttempt) {
            // 分阶段超时：引擎未开始（资源/启动）180 秒未推进即呈现
            // 超时，不再陪跑部署上限转 30 分钟；进入引擎部署后才
            // 用部署上限。轮询状态推进，阶段切换自动换时限。
            while (true) {
                val state = app.state.value
                if (state == ImeApplication.AppState.Finished ||
                    state == ImeApplication.AppState.Failed
                ) break
                val limit = if (state == ImeApplication.AppState.EngineStarting) {
                    INIT_TIMEOUT_MS
                } else {
                    PRE_ENGINE_TIMEOUT_MS
                }
                if (SystemClock.elapsedRealtime() - timeoutStartMs >= limit) {
                    timedOut = true
                    break
                }
                delay(1_000L)
            }
        }

        // U-M6：LaunchedEffect 不可条件调用——重组时序会决定副作用
        // 是否进入／退出；改无条件调用、内部分支。
        LaunchedEffect(initState) {
            if (initState == ImeApplication.AppState.Finished) {
                setResult(RESULT_OK)
                finish()
            }
            // 失败态不再等超时：立即展示原因与重试/退出入口。
            if (initState == ImeApplication.AppState.Failed) {
                timedOut = true
            }
        }

            val (titleRes, descRes) = when (initState) {
                ImeApplication.AppState.ResourcePreparing -> R.string.initializing to R.string.initializing_desc
                ImeApplication.AppState.EngineStarting -> R.string.starting_engine to R.string.starting_engine_desc
                else -> R.string.initializing to R.string.initializing_desc
            }
            // 诊断口径：缺包时直接说缺包，不再沿用「正在释放资源文件」
            val shownDesc = when {
                !hasResAsset -> "安装包缺少 assets/resource.zip（资源未随包打包）"
                startupError != null -> startupError
                else -> null
            }

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (timedOut && initState != ImeApplication.AppState.Finished) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.init_timeout_title),
                                style = com.jobeen.ime.ui.theme.prism.prismType.headline,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                text = stringResource(R.string.init_timeout_message),
                                style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                textAlign = TextAlign.Center,
                            )

                            if (shownDesc != null) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = shownDesc,
                                    style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                            }

                            Spacer(Modifier.height(24.dp))

                            // 重试 = 重新计时再等一轮：进程内重跑初始化
                            // 不安全（AppStartup 步骤失败被吞、引擎切换
                            // 不可重入），故不重启引擎；若后台仍在跑，
                            // 本轮内完成仍会走 Finished 分支正常退出。
                            com.jobeen.ime.ui.theme.prism.PrismWideButton(
                                text = stringResource(R.string.schema_switch_retry),
                                onClick = {
                                    timedOut = false
                                    timeoutStartMs = SystemClock.elapsedRealtime()
                                    timeoutAttempt++
                                },
                                modifier = Modifier.width(200.dp),
                                height = 44.dp,
                            )

                            Spacer(Modifier.height(8.dp))

                            // 退出 = 关本页回主页面（RESULT_CANCELED）：
                            // 不杀后台初始化、不重启应用；要全新重跑
                            // 初始化需退出应用后重新打开（进程重建时
                            // AppStartup 自然重走全程）。
                            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                                text = stringResource(R.string.schema_banner_close),
                                onClick = {
                                    setResult(RESULT_CANCELED)
                                    finish()
                                },
                                modifier = Modifier.width(200.dp),
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            LoadingIndicator(
                                modifier = Modifier.size(72.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )

                            Spacer(Modifier.height(24.dp))

                            Text(
                                text = stringResource(titleRes),
                                style = com.jobeen.ime.ui.theme.prism.prismType.headline,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                text = shownDesc ?: stringResource(descRes),
                                style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                                color = if (shownDesc != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                },
                                textAlign = TextAlign.Center,
                            )

                            // 构建标识：现场无 adb 时凭这一行就能确认装的是哪一包
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "build ${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE}) · " +
                                    if (hasResAsset) "res✓" else "res✗",
                                style = com.jobeen.ime.ui.theme.prism.prismType.footnote,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            )
                        }
                    }
                }
            }
    }

    companion object {
        /**
         * 初始化超时：取部署超时口径的上限，不发明更短的时限。
         * SchemePackageImport.deployTimeoutMs 为 180 秒基线＋每
         * 8MiB 加 30 秒、上限 1800 秒；初始化 = 资源解压＋引擎
         * 首次部署，单部署本身就可合法地走到该上限，故本页时限
         * 直接取上限 1800 秒，绝不短于任何一次合法部署。
         */
        private const val INIT_TIMEOUT_MS = 1_800_000L

        /** 引擎开始前（资源释放/启动）超时：180 秒。 */
        private const val PRE_ENGINE_TIMEOUT_MS = 180_000L
    }
}

@Composable
private fun LoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color,
) {
    val transition = rememberInfiniteTransition(label = "loading")

    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            // 连续循环用 linear：默认 FastOutSlowIn 会让每 1200ms 周期转速先慢后快再慢。
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation",
    )

    val headAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 290f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "headAngle",
    )

    val tailAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 290f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "tailAngle",
    )

    Canvas(modifier = modifier) {
        val strokeWidth = 5.dp.toPx()
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

        drawArc(
            color = color.copy(alpha = 0.15f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )

        drawArc(
            color = color,
            startAngle = rotation + tailAngle,
            sweepAngle = headAngle,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
    }
}
