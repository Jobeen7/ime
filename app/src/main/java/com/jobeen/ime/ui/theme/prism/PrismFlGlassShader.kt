// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

/*
 * 上游 液态玻璃着色器的 AGSL 移植。
 *
 * 原文：prism_ui `shaders/liquid_glass.frag`（591 行 GLSL，Apache-2.0）
 * 下载在 C:\dev\ref\prism\liquid_glass.frag
 *
 * 保留的光学主干（上游 的玻璃和 Kyant 的 lens() 拉开差距的地方）：
 *
 *   1. 圆角矩形 SDF → 得到「离边缘多远(inset)」和法线 normal；
 *   2. 折射按 UIKit 的斜面 profile 算位移：
 *        depth = min(refraction, halfMinor) * (1 - sqrt(1 - rise²))
 *      rise 在边缘为 1、斜面内侧为 0，边缘那一圈把外侧内容压扁镜像进来；
 *      refraction 为负时走 lens 分支（凸起镜头，向外镜像）；
 *   3. 色散：沿法线镜像方向把红蓝两通道各偏 0.5*dispersion，
 *      从边缘往里 7dp 保持、7→10dp 收拢（kPartHold / kPartReach）；
 *   4. haze：第二张模糊捕获（hazeBlur 15.6dp），按 uHaze 份额与清晰版混合。
 *      这是底栏看起来「匀、平、有雾」的原因——之前漏了它，所以底栏一直发亮发灰；
 *   5. contrast（uGlow.w）：当背后内容比 tint 亮时把 tint 加厚，保证前景可读；
 *   6. rim 亮线：按 |normal.y| 的平方加权，顶部/底部最亮，两端渐隐；
 *   7. rim 暗线：0.67dp 宽，取最外圈像素压暗（kLineCap 0.298）。
 *
 * 没搬的部分（底栏用不到，全部按 0 处理）：
 *   uOutlined/uProfile 轮廓、uPills/uGoo 药丸流动、uShine* 菜单高光、uVeil 遮罩。
 *
 * 数值来源（prism_ui liquid_glass.dart，字段顺序与 .frag 一致）：
 *   底栏  = LiquidGlassStyle.pill  → tint _darkGlassTint@0.48、contrast -0.4、
 *                                   blur 0、haze 0.72 / hazeBlur 15.6、
 *                                   saturation 1.925、rim 0.35、refraction 60、bevel 20
 *   滑块  = LiquidGlassStyle.lens  → tint transparent、refraction -4.3、bevel 5.5、
 *                                   brightness 1.33、rim 0.3、endShade 0.045、
 *                                   dispersion 6.5、rimBlur 1.5、hairline 0.42
 *
 * 注意：底栏用的是 `pill`，不是 `menu`。之前误抄 menu（tint 0.63 / sat 1.75 /
 * brightness 1.8 / rim 0），底栏因此比页面亮 28 级、且没有亮边。
 */

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import com.kyant.backdrop.BackdropEffectScope

/** 编译一次、按帧改 uniform。 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun newGlassShader(): RuntimeShader = RuntimeShader(GLASS_AGSL)

/**
 * 把一块玻璃的参数喂进 shader。
 *
 * @param haze 第二张模糊捕获的份额（0 表示不启用）。
 * @param hazeBlurDp haze 捕获的高斯半径（dp）。
 * @param contrast 对应 `uGlow.w`：负数表示「背后比 tint 亮就加厚 tint」。
 * @param frostReachPx 额外的十字采样半径，通常传 0。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun BackdropEffectScope.drawFlGlass(
    shader: RuntimeShader,
    widthDp: Float,
    heightDp: Float,
    bevelDp: Float,
    frostReachPx: Float,
    refractionDp: Float,
    saturation: Float,
    brightness: Float,
    tint: Color,
    rim: Float,
    rimWidthDp: Float,
    endShade: Float,
    hairline: Float,
    dispersionDp: Float,
    rimTail: Float,
    rimFocus: Float,
    rimAdded: Float,
    hairlineSide: Float,
    haze: Float = 0f,
    hazeBlurDp: Float = 0f,
    contrast: Float = 0f,
) {
    shader.setFloatUniform("uSize", size.width, size.height)
    shader.setFloatUniform("uDensity", density)
    shader.setFloatUniform("uShape", widthDp, heightDp, bevelDp, frostReachPx)
    shader.setFloatUniform("uOptics", refractionDp, saturation, brightness)
    shader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, tint.alpha)
    shader.setFloatUniform("uLight", rim, rimWidthDp, endShade)
    shader.setFloatUniform("uEdge", hairline, dispersionDp, 0f)
    shader.setFloatUniform("uRim", rimTail, rimFocus, rimAdded, hairlineSide)
    shader.setFloatUniform("uFrost", frostReachPx, 0f)
    shader.setFloatUniform("uHaze", haze, hazeBlurDp)
    shader.setFloatUniform("uGlow", 0f, 0f, 0f, contrast)
    renderEffect = RenderEffect
        .createRuntimeShaderEffect(shader, "uContent")
        .asComposeRenderEffect()
}

private const val GLASS_AGSL = """
uniform shader uContent;

uniform float2 uSize;      // 输入纹理尺寸（px）
uniform float  uDensity;   // px / dp
uniform float4 uShape;     // 宽、高、斜面宽、霜化半径（dp）
uniform float3 uOptics;    // 折射深度、饱和度、亮度
uniform float4 uTint;      // 直通 alpha
uniform float3 uLight;     // rim 强度、rim 淡出宽、两端压暗
uniform float3 uEdge;      // 暗线强度、色散 dp、rim 霜化
uniform float4 uRim;       // 尾部占比、末端曲线、叠加方式、侧面暗线
uniform float2 uFrost;     // 采样半径 px
uniform float2 uHaze;      // 雾份额、雾模糊半径 dp
uniform float4 uGlow;      // rgb、w = 对比度

// 与 .frag 同名常量，数值与 .frag 保持一致。
const float kLine = 0.67;
const float kLineCap = 0.298;
const float kEndShade = 3.0;
const float kPartReach = 10.0;
const float kPartHold = 7.0;
const float kRimTail = 4.5;
const float kGoldenAngle = 2.39996323;
const int kHazeTaps = 16;
const float3 kLuma = float3(0.299, 0.587, 0.114);

float4 texel(float2 p) {
    return uContent.eval(clamp(p, float2(0.0), uSize - 1.0));
}

float sdRoundBox(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float2 roundBoxNormal(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - halfSize + r;
    float2 n;
    if (q.x > 0.0 && q.y > 0.0) {
        n = normalize(q);
    } else if (q.x > q.y) {
        n = float2(1.0, 0.0);
    } else {
        n = float2(0.0, 1.0);
    }
    return n * sign(p);
}

// .frag 的 FROST_DISC：Vogel 盘 + 指数衰减。haze 捕获就是靠它近似出来的。
float4 hazeDisc(float2 p) {
    float reach = uHaze.y * uDensity;
    if (reach <= 0.5) {
        return texel(p);
    }
    float decay = exp(-2.2 / float(kHazeTaps));
    float weight = sqrt(decay);
    float turnC = cos(kGoldenAngle);
    float turnS = sin(kGoldenAngle);
    float2 ray = float2(1.0, 0.0);
    float4 sum = float4(0.0);
    float total = 0.0;
    for (int i = 0; i < kHazeTaps; i++) {
        float spread = sqrt((float(i) + 0.5) / float(kHazeTaps));
        sum += texel(p + ray * reach * spread) * weight;
        total += weight;
        weight *= decay;
        ray = float2(ray.x * turnC - ray.y * turnS, ray.x * turnS + ray.y * turnC);
    }
    return sum / total;
}

// backdrop 的 blur 已经做掉主要模糊，这里只补一个十字采样，压掉折射后的锯齿。
float4 sampleFrost(float2 p) {
    if (uFrost.x <= 0.5) {
        return texel(p);
    }
    float4 s = texel(p) * 2.0;
    s += texel(p + float2(uFrost.x, 0.0));
    s += texel(p - float2(uFrost.x, 0.0));
    s += texel(p + float2(0.0, uFrost.x));
    s += texel(p - float2(0.0, uFrost.x));
    return s / 6.0;
}

half4 main(float2 fragCoord) {
    float2 point = fragCoord / uDensity;
    float2 halfSize = uShape.xy * 0.5;
    float halfMinor = min(halfSize.x, halfSize.y);
    float2 centered = point - halfSize;

    float radius = halfMinor;
    float inset = max(-sdRoundBox(centered, halfSize, radius), 0.0);
    float2 normal = roundBoxNormal(centered, halfSize, radius);
    float edge = inset;

    bool lens = uOptics.x < 0.0;
    float bevel = max(min(uShape.z, halfMinor * 0.5), 1e-3);
    float rise = 1.0 - clamp(inset / bevel, 0.0, 1.0);

    float2 shift = float2(0.0);
    if (lens) {
        // 负折射：凸起镜头，向外镜像采样。
        shift = normal * -uOptics.x * smoothstep(0.0, bevel, inset)
            * (1.0 - smoothstep(bevel, halfMinor, inset));
    } else {
        float depth = min(uOptics.x, halfMinor) * (1.0 - sqrt(1.0 - rise * rise));
        shift = -normal * depth;
    }

    float2 ptPx = point * uDensity;
    float2 shiftPx = shift * uDensity;
    float4 base = sampleFrost(ptPx + shiftPx);

    if (uEdge.y > 0.0 && inset < kPartReach) {
        float2 part = normal.yx * 0.5 * uEdge.y
            * (0.6 + 0.4 * abs(normal.y) * max(1.0 - inset / kPartHold, 0.0))
            * (1.0 - smoothstep(kPartHold, kPartReach, inset));
        float4 red = sampleFrost(ptPx + shiftPx + part * uDensity);
        float4 blue = sampleFrost(ptPx + shiftPx - part * uDensity);
        base = float4(red.r, base.g, blue.b, max(base.a, max(red.a, blue.a)));
    }

    // haze：与第二张模糊捕获混合。底栏 haze 0.72 —— 少了这一步底栏会又亮又灰。
    if (uHaze.x > 0.0) {
        base = mix(base, hazeDisc(ptPx + shiftPx), uHaze.x);
    }

    float alpha = base.a;
    float3 color = base.rgb / max(alpha, 1e-4);
    color = mix(float3(dot(color, kLuma)), color, uOptics.y) * uOptics.z;
    color *= 1.0 - uLight.z * abs(normal.x) * exp(-inset / kEndShade);

    // contrast：背后比 tint 亮就把 tint 加厚，保证内容可读。
    float clash = 0.0;
    if (uGlow.w != 0.0) {
        float2 h = uSize * 0.5;
        float4 behind = texel(ptPx)
            + texel(ptPx + float2(-h.x * 0.6, -h.y * 0.5))
            + texel(ptPx + float2( h.x * 0.6, -h.y * 0.5))
            + texel(ptPx + float2(-h.x * 0.6,  h.y * 0.5))
            + texel(ptPx + float2( h.x * 0.6,  h.y * 0.5));
        behind *= 0.2;
        float behindLuma = dot(behind.rgb / max(behind.a, 1e-4), kLuma);
        clash = clamp(
            (sign(uGlow.w) * (dot(uTint.rgb, kLuma) - behindLuma) - 0.3) / 0.5,
            0.0,
            1.0
        );
    }

    float cover = uTint.a + (1.0 - uTint.a) * clash * abs(uGlow.w);
    float3 glass = color * alpha * (1.0 - cover) + uTint.rgb * cover;
    float coverage = alpha * (1.0 - cover) + cover;

    float within = max(edge - kLine, 0.0);
    float facing;
    if (lens) {
        facing = smoothstep(0.65, 0.95, abs(normal.y));
    } else {
        float r2 = normal.y * normal.y;
        float r4 = r2 * r2;
        float r16 = r4 * r4 * r4 * r4;
        facing = mix(r2, 0.5 * r2 * abs(normal.y) * (1.0 + r16), uRim.y);
    }
    float band = clamp(1.0 - within / max(uLight.y, 1e-3), 0.0, 1.0);
    float tail = clamp(1.0 - max(inset - kLine, 0.0) / kRimTail, 0.0, 1.0);
    float shine = min(uLight.x * facing * mix(band, tail, uRim.x), 1.0);
    glass += (float3(coverage) - (1.0 - uRim.z) * glass) * shine;

    float line = clamp((kLine - edge) * uDensity + 0.5, 0.0, 1.0);
    float across = abs(normal.x);
    float darken = mix(uEdge.x, uRim.w, across * across * across);
    if ((uEdge.x > 0.0 || uRim.w > 0.0) && line > 0.0) {
        float4 under = texel(ptPx);
        float3 dark = max(under.rgb - kLineCap * under.a, 0.22 * under.rgb);
        glass = mix(glass, mix(under.rgb, dark, darken), line);
        coverage = mix(coverage, under.a, line);
    }

    return half4(min(glass, float3(coverage)), coverage);
}
"""
