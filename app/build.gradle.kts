plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * D-L3（WO36）构建期盖戳：内置万象方案版本取自随包 resource.zip
 * 内的 shared/version.txt，不再手写常量（常量曾停在 v18.0.15 与
 * 实际内置 18.1.0 脱节，方案页本地版本错报）。配置期读取：zip
 * 不在／条目缺失／内容非法时回落到哨兵值并告警，不让
 * 构建失败——resource.zip 是 gitignored 生成物，干净检出时可
 * 能不在。回落值是哨兵（WO45 P3：旧回落值 18.1.13 与真实
 * 18.1.13 无法区分，WanxiangUpdateManagerTest 钉住
 * BUILTIN_SCHEMA_VERSION == "v18.1.13" 时 zip 缺失也照过；
 * 哨兵使测试在 zip 缺失时失败，显式告警）。
 * 盖戳验证：unzip -p app/src/main/assets/resource.zip
 * shared/version.txt 应为 18.2.4，且 WanxiangUpdateManagerTest
 * 钉住 BUILTIN_SCHEMA_VERSION == "v18.2.4"（该测试只在盖戳值
 * 正确时通过；换包时须同步改测试里的钉住值）。
 * 注意：构建脚本里 `java` 会解析到 Java 插件扩展，不能写
 * `java.util.zip.ZipFile` 全限定名，故用上面 import；`try` 不作
 * 返回值表达式，用语句形式＋显式 return。
 */
fun readBundledWanxiangVersionForStamp(): String {
    val fallback = "0.0.0-unknown"
    val zipFile = file("src/main/assets/resource.zip")
    if (zipFile.isFile) {
        // 资源包哈希门（.24.9 事故：worktree 拷了旧 Lite 包、验包没跑
        // 就发，手机差量解压成拼凑状态、同步导出失败）。zip 在场时
        // 哈希必须与登记值一致，否则构建直接失败，错包出不了门；
        // 换内置包时同步改这里、tools/verify_release.sh 与
        // tools/wanxiang-builtin/README.md 三处登记。
        val expectedSha256 =
            "0ad0e71b3f4f6e2d1328010d831cb79e1c1d8fb91015463317b9de3ceaaea92f"
        val digest = MessageDigest.getInstance("SHA-256")
        zipFile.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
        if (actualSha256 != expectedSha256) {
            throw GradleException(
                "resource.zip 哈希不符：期望 $expectedSha256，实际 $actualSha256。" +
                    "多半是拷了旧包（Lite）或漏跑 build-resource.sh，构建中止。",
            )
        }
    }
    if (!zipFile.isFile) {
        logger.warn("D-L3: resource.zip 缺失，BUILTIN_SCHEMA_VERSION 回落到 v$fallback")
        return fallback
    }
    try {
        ZipFile(zipFile).use { zip ->
            val entry = zip.getEntry("shared/version.txt")
            if (entry == null) {
                logger.warn("D-L3: resource.zip 内无 shared/version.txt，BUILTIN_SCHEMA_VERSION 回落到 v$fallback")
                return fallback
            }
            val text = zip.getInputStream(entry).bufferedReader().readText().trim()
            if (!text.matches(Regex("\\d+\\.\\d+\\.\\d+.*"))) {
                logger.warn("D-L3: shared/version.txt 内容非法（'$text'），BUILTIN_SCHEMA_VERSION 回落到 v$fallback")
                return fallback
            }
            return text
        }
    } catch (e: Exception) {
        logger.warn("D-L3: 读 resource.zip 失败（${e.message}），BUILTIN_SCHEMA_VERSION 回落到 v$fallback")
        return fallback
    }
}

@Suppress("UnstableApiUsage") android {
    namespace = "com.jobeen.ime"
    compileSdk = 37
    // 显式锁定 NDK 版本，避免换机器或 AGP 升级时默认 NDK 悄悄变化、
    // 原生产物不可复现（取本机实际在用版本）
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.jobeen.ime"
        minSdk = 24
        //noinspection OldTargetApi
        targetSdk = 36
        versionCode = 323
        versionName = "1.1.24.14"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 应用名/输入法名不写在 strings.xml 里：debug 需要在同一资源名上
        // 覆盖成不同值（见 buildTypes.debug），resValue 按构建类型生成
        resValue("string", "app_name", "Jime")

        // D-L3 构建期盖戳：内置万象版本由构建期从 resource.zip 内
        // shared/version.txt 取值生成（见文件头 readBundledWanxiangVersionForStamp），
        // 运行时只作 shared/version.txt 读不到时的兜底。
        // 引擎库版本：与 cpp/CMakeLists.txt 的 JIME_RIME_VERSION 同值，
        // 升引擎时两处一起改。关于页只读此常量，不触碰 native
        // （.48 点关于页即崩，native 查询整段移除）。
        buildConfigField("String", "RIME_VERSION", "\"1.19.2\"")
        buildConfigField(
            "String",
            "BUILTIN_SCHEMA_VERSION",
            "\"v${readBundledWanxiangVersionForStamp()}\"",
        )

        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
                arguments += "-DENABLE_LOGGING=OFF"
                arguments += "-DALSO_LOG_TO_STDERR=OFF"
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
        }
    }

    packaging {
        // window-core 与 window-core-jvm
        // 两个包都带同路径 LICENSE 文本，类不冲突、仅资源文件撞路径，排除即可
        resources {
            excludes += "META-INF/androidx/window/window-core/LICENSE.txt"
        }
        jniLibs {
            useLegacyPackaging = true
            // QNN 运行时已删除：剔除 sherpa-onnx AAR 内随包的 QNN 原生库
            //（选包写死 int8 家族、运行时无 QNN 路径，此前为纯死重量）
            excludes += listOf(
                "**/libQnnHtp.so",
                "**/libQnnSystem.so",
                "**/libQnnHtpV81*.so",
            )
        }
    }

    // Jime 专用持久签名：VM 重置会丢 /root/.android 下的 debug key，
    // 为避免签名变化导致无法覆盖安装，所有构建统一用此 key。
    // 密码放在 ~/.gradle/gradle.properties（JIME_*），不进仓库；没有配置时回退默认 debug 签名。
    signingConfigs {
        create("jimeStable") {
            val ksPath = project.findProperty("JIME_STORE_FILE") as String?
            if (ksPath != null && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = project.findProperty("JIME_STORE_PASSWORD") as String?
                keyAlias = project.findProperty("JIME_KEY_ALIAS") as String?
                keyPassword = project.findProperty("JIME_KEY_PASSWORD") as String?
            }
        }
    }

    buildTypes {
        debug {
            // debug 带 .debug 后缀，与正式版不同包名：同机可并存，
            // 跑仪器测试/调试装包不会覆盖或清掉正式版的数据
            applicationIdSuffix = ".debug"
            // 同机并存时与正式版区分应用名/输入法名，避免启用错输入法
            resValue("string", "app_name", "Jime Debug")
            val ksPath = project.findProperty("JIME_STORE_FILE") as String?
            if (ksPath != null && file(ksPath).exists()) {
                signingConfig = signingConfigs.getByName("jimeStable")
            }
        }
        release {
            // 与已发布版本同一把 key，保证覆盖升级；无配置时回退默认 debug 签名
            val ksPath = project.findProperty("JIME_STORE_FILE") as String?
            if (ksPath != null && file(ksPath).exists()) {
                signingConfig = signingConfigs.getByName("jimeStable")
            }
            // R8 第二步：2026-10-01 开启 isShrinkResources（资源均为静态引用，无动态 getIdentifier）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
        // WO52 3.1b：IRimeService.aidl（:ime Service Binder 面）
        aidl = true
        // app_name 走 resValue 按构建类型生成（见 defaultConfig）
        resValues = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add("src/main/libs")
            assets {
                directories.add("src/main/assets")
                // 许可证文件单源生成的 assets（见 syncLicenses 任务）
                directories.add("build/generated/licensesAssets")
            }
        }
    }

    // Lint 基线（WO47）：195 条存量冻结（实数以 lint-baseline.xml
    // 的 issue 条目为准，改基线时同步本注释）——
    // UseKtx 68、LocalContextGetResourceValueCall 47（回调 lambda 里
    // 调不了 stringResource()，换语言不刷新对本应用零影响）、
    // LogNotTimber 20、AutoboxingStateCreation 20，其余 40 条散在
    // 13 类。新增的同类错误仍会拦 CI；存量只减不增，修掉一条
    // 就从基线删一条，注释计数随之更新。
    lint {
        baseline = file("lint-baseline.xml")
    }
}

// 许可证单源：根目录 THIRD_PARTY_NOTICES.md 与 licenses/ 是唯一维护源，
// 构建时同步进生成的 assets 目录随 APK 分发（应用内「关于 → 开源许可」
// 读 assets/licenses/）。不要再往 app/src/main/assets 里放手工副本。
val syncLicenses = tasks.register<Copy>("syncLicenses") {
    from(rootProject.file("THIRD_PARTY_NOTICES.md")) {
        into("licenses")
    }
    from(rootProject.file("licenses")) {
        into("licenses")
    }
    into(layout.buildDirectory.dir("generated/licensesAssets"))
}
tasks.named("preBuild") {
    dependsOn(syncLicenses)
}

// release 构建 fail-fast：JIME 持久签名未配置时，release 的 signingConfig
// 不会被赋值，AGP 产出未签名包——能装但覆盖不了已发布版本，且构建不报错、
// 极易误发。仅当本次调用包含 release 产物任务时拦截；debug 构建、单元测试、
// lint 等不受影响（debug 仍可回退默认签名）。产物任务判定：任务名含
// Release 且以前缀 assemble/bundle/install/publish/package/sign 任一
// 开头——旧版只筛前四类，漏了直接跑 packageRelease（assemble 的
// 依赖链外单点产物入口）与签名任务；testReleaseUnitTest、lintRelease、
// mergeReleaseResources 等非产物任务前缀不在此列，恒不拦截。
// 判断按实际任务图（taskGraph.whenReady）而非 startParameter 原始字符串：
// 命令行缩写（aR）与聚合任务（build 经 assemble 带出 assembleRelease）的
// 原始字符串都对不上 Release 任务名，会漏拦；任务图展开后是真实任务名。
val jimeKsPath = project.findProperty("JIME_STORE_FILE") as String?
val jimeSigningConfigured = jimeKsPath != null && file(jimeKsPath).exists()
if (!jimeSigningConfigured) {
    // whenReady 在 Kotlin DSL 里用对象表达式实现 Action，避免 SAM 推断歧义
    gradle.taskGraph.whenReady(
        object : org.gradle.api.Action<org.gradle.api.execution.TaskExecutionGraph> {
            override fun execute(graph: org.gradle.api.execution.TaskExecutionGraph) {
                val releaseTaskRequested = graph.allTasks.any { task ->
                    val name = task.name
                    name.contains("Release") &&
                        (name.startsWith("assemble") || name.startsWith("bundle") ||
                            name.startsWith("install") || name.startsWith("publish") ||
                            name.startsWith("package") || name.startsWith("sign"))
                }
                if (releaseTaskRequested) {
                    throw GradleException(
                        "JIME 签名配置缺失（gradle.properties 未配置 JIME_STORE_FILE 或 key 文件不存在），" +
                            "release 构建已拦截：未签名包无法覆盖升级已发布版本。"
                    )
                }
            }
        }
    )
}

// Room 架构导出（配合 @Database exportSchema=true）：每次版本升级把
// schema JSON 生成到 app/schemas 并随代码提交，供迁移测试比对
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Kyant0 AndroidLiquidGlass (Backdrop)
    implementation("io.github.kyant0:backdrop:2.0.2")
    // Kyant0 的 shapes 库（Capsule / RoundedRectangle）：backdrop 只把它当 runtime
    // 传递依赖，编译期拿不到 Capsule，必须显式声明。官方底栏的圆角形状就来自这里。
    implementation("io.github.kyant0:shapes:1.2.1")
    // sherpa-onnx 1.13.5-qnn：唯一本地 AAR，来源 k2-fsa/sherpa-onnx releases；
    // sha256: 49fb0cb0e8ff126471080886f47cae6e71fc253ce0e348036da4c7ca7dd74f3a
    implementation(files("libs/sherpa-onnx-1.13.5-qnn.aar"))
    // 内嵌 Tailscale tsnet 节点桥（Go gomobile AAR，源码 native/tsbridge，
    // 构建脚本 native/tsbridge/build.sh；只含 arm64-v8a libgojni.so）
    implementation(files("libs/tsbridge.aar"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)
    implementation(libs.okhttp)
    implementation(libs.rhino)
    implementation(libs.commons.compress)
    implementation(libs.zxing.android.embedded)
    implementation(libs.splitties.bitflags)
    implementation(libs.splitties.views.dsl)
    implementation(libs.splitties.views.dsl.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.autofill)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.material)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    // androidTest 传递依赖要求 concurrent-futures 1.2.0，而运行时
    // 一致性解析把 androidTest 钉在运行时解析出的 1.1.0，干净
    // 环境解析直接冲突失败（CI 实跑坐实）。把运行时约束抬到
    // 1.2.0 对齐，校验表已有该版本登记。
    constraints {
        implementation("androidx.concurrent:concurrent-futures:1.2.0")
        implementation("com.google.errorprone:error_prone_annotations:2.30.0")
    }
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// 设计令牌静态守卫（P2-10）：禁止在 ui/screen 下新增硬编码令牌——
// Color(0x…)、fontSize = N.sp、RoundedCornerShape(N.dp) 一律走 PrismTokens。
// 现存命中已登记在 tools/design-tokens-baseline.txt（基线，只减不增）：
// 基线外的命中即失败；基线里已不存在的条目同样失败（2026-12-16
// 核查 C5：只警告会让过期条目永久躺着），删掉过期条目即可。
// 白名单：LogScreen.kt（终端配色）整文件不扫；PrismTokens 本身在 ui/theme
// 下，不在扫描范围。挂在 lint 下，CI 的 lint 步骤与本地 lint 都会跑。
tasks.register("checkDesignTokens") {
    group = "verification"
    description = "Forbids new hardcoded design tokens under ui/screen (baseline: tools/design-tokens-baseline.txt)."
    val screenDir = layout.projectDirectory.dir("src/main/java/com/jobeen/ime/ui/screen")
    val baselineFile = rootProject.file("tools/design-tokens-baseline.txt")
    inputs.dir(screenDir)
    inputs.file(baselineFile)
    doLast {
        val patterns = listOf(
            "COLOR" to Regex("Color\\(0x"),
            "FONT_SIZE" to Regex("fontSize\\s*=\\s*\\d+(\\.\\d+)?\\.sp"),
            "CORNER" to Regex("RoundedCornerShape\\(\\d+(\\.\\d+)?\\.dp"),
        )
        val baseline = if (baselineFile.exists()) {
            baselineFile.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.toSet()
        } else {
            emptySet()
        }
        val found = mutableSetOf<String>()
        screenDir.asFile.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") && it.name != "LogScreen.kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    patterns.forEach { (name, regex) ->
                        if (regex.containsMatchIn(line)) {
                            found += "app/src/main/java/com/jobeen/ime/ui/screen/${file.name}:${index + 1}:$name"
                        }
                    }
                }
            }
        val fresh = found - baseline
        val stale = baseline - found
        if (fresh.isNotEmpty() || stale.isNotEmpty()) {
            throw GradleException(
                "checkDesignTokens: ${fresh.size} new hardcoded design token(s) under ui/screen (use PrismTokens instead), " +
                    "${stale.size} stale baseline entr(ies) to remove:\n" +
                    (fresh.sorted().map { "new: $it" } + stale.sorted().map { "stale: $it" })
                        .joinToString("\n")
            )
        }
        logger.lifecycle("checkDesignTokens: ${found.size} token(s), 0 new, 0 stale baseline entries.")
    }
}
tasks.named("lint") {
    dependsOn("checkDesignTokens")
}
