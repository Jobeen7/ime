# 内置万象方案（app/src/main/assets/resource.zip）的可复现来源

`app/src/main/assets/resource.zip` 不入版本库（.gitignore 排除），本目录保存其中**经 Jime 适配的五个文件**与**预测模型文件 predict.marisa**，使内置方案可审计、可复现：

- `default.yaml`
- `wanxiang_t9.schema.yaml`
- `wanxiang_lite.schema.yaml`
- `wanxiang_english.schema.yaml`
- `wanxiang_mixedcode.schema.yaml`
- `predict.marisa`（预测模型，来源见下节）

## 重打包步骤

优先用同目录的 `build-resource.sh` 一键打包（固定官方包下载地址与 sha256、固定排序与时间戳，输出可复现；脚本依赖 bash、curl、python3，大小与 sha256 校验均走 python3，不依赖 GNU coreutils）。手工流程等价如下：

1. 取官方 [rime-wanxiang](https://github.com/amzxyz/rime-wanxiang) 的 **lite** 发布 zip（当前内置对应版本见包内 `shared/version.txt`，现为 18.4.0）。官方包为根目录平铺、没有 `shared/` 目录，重打包时整个目录树放入 `shared/`。
2. 解压后，用本目录五个文件覆盖 `shared/` 下的同名文件。
3. 补入 `model/predict.marisa`（来源见下节），将整个目录树（`shared/`、`model/`）重新打包为 zip，放到 `app/src/main/assets/resource.zip`。
4. 升 versionCode 后，App 启动时比对 MD5，有变化才解压覆盖旧方案（versionCode 未变时连 MD5 都不算，见下节换包纪律）；发版验包须逐项核对下述六处适配都在成品包内。

**换包纪律：换 resource.zip 必须同时升 versionCode。** App 启动的资源检查先看版本号：versionCode 未变且哨兵文件 `shared/default.yaml` 存在时直接跳过（连 MD5 都不算），新包不会被解压；只有 versionCode 变化后才会算 MD5 并按需解压（见 AppStartup.releaseResourcesIfNeeded）。

## model/ 的来源

`model/predict.marisa`（37,366,176 字节，sha256 `bcd55c3e7b149a5611cde4d027781710f50533c90e67ab9fc7824e96ff62701d`）不在官方 lite zip 内，是 Jime 自有的预测模型文件，历次换方案包时原样保留、不随官方包更换。本目录的 `predict.marisa` 即受控副本，随版本库一起检出（resource.zip 不入版本库的例外：该文件不可重建，故与 sherpa AAR 同属入版本库的二进制输入）；`build-resource.sh` 打包时从本目录取它并按上述 sha256 校验，不符即停。

## 当前成品登记

当前 `app/src/main/assets/resource.zip`（官方 lite 18.4.0 ＋ 本目录六处适配）：

- 大小：58,025,131 字节
- sha256：`d3bd5bde1bcc1b98185dfc116cb5b187932b9676a352e26bd54fb4aacb5492e8`
- 登记日期：2026-12-14（包内五文件与适配源逐字节复测一致；六处适配逐项核验通过；与上游 v18.4.0 的唯一差异即五适配文件；predict.marisa 未变；18.3.0 成品曾为官方原样未带六处适配，本次按适配重打恢复；上游 18.3.0→18.4.0 五适配文件仅 t9 一行 max_context_length，其余变化在 lua/词库）
- 生成环境：Python 3.12.3 / zlib 1.3（deflate 输出与 zlib 实现有关，跨机器核对成品时连同此项一起比对）

## 18.2.1 换包时顺带的上游更名／改动（非 Jime 适配，下次换包须重核）

1. lite 的 `lua_translator@*wanxiang.set_schema` 更名为 `set_input_types`（上游 lua 文件同步更名），本目录 lite 副本已同步改名；旧名在 18.2.1 包内已无任何引用。
2. 上游删了 `wanxiang_algebra.yaml` 的 `english:` 整段（混合派生／全拼），本目录 english 副本原先的 `__patch` 引用随之失效，改为照抄上游 18.2.1 的 8 行 inline derive（数字类派生上游已删，不再恢复）。

换包重打后必须同步更新此登记，否则成品无从审计。

## 相对官方 lite 包的六处适配（缺一即回归）

1. **方案清单启用四方案**：`default.yaml` 的 `schema_list` 启用 `wanxiang_t9`、`wanxiang_lite`、`wanxiang_english`、`wanxiang_mixedcode`（官方只启用 lite，其余为注释行）。librime 按此清单给出可用方案，缺谁谁从方案列表消失。
2. **方案 `schema:` 段布局注入**：四个方案的 `schema:` 段带 Jime 定制字段，App 与定制 librime 据此决定键盘布局与候选类型——t9：`layout: "T9"`、`punctuation: "FullWidth"`、`kind: "PinYin"`、`candidateKind: "T9PinYin"`；lite：`"Qwerty"`/`"FullWidth"`/`"PinYin"`/`"PinYin"`；english：`"Qwerty"`/`"HalfWidth"`/`"English"`（无 candidateKind）；mixedcode：`"Qwerty"`/`"HalfWidth"`/`"PinYin"`/`"PinYin"`（半角：上游无 punctuator，标点直通原样）。缺失时九宫格会退化成 26 键全键盘。
3. **顶层 `options:` 段**：t9/lite/english 三个方案各有一段 Jime 自有声明（`traditional_chinese_enabled`→`s2t`、`emoji_enabled`→`emoji`、`ascii_mode_enabled`→`ascii_mode`），OptionsApplier 靠它把功能面板的繁体/表情/英文输入三项偏好刷进引擎，缺失时三项开关与引擎脱节。**三段长度相同但 `lock` 标记逐方案不同，必须各自按本目录文件原样使用**：t9/lite 的 ascii 段为 `lock: true`（英文直输由键盘中英键控制）、trad 段为 `lock: false`；english 相反（ascii 段 `lock: false`，面板「英文输入」靠它在英文方案里开关 ascii 直输；trad 段 `lock: true`）。mixedcode 没有 options 段：上游无 switches，options 无桥可接。

4. **T9 单字母缩写拼写恢复**（2026-10-20 新增）：`wanxiang_t9.schema.yaml` 的 `speller/algebra` 里，官方 18.1.6 将单字母缩写拼写两行注释掉——小写行 `#- abbrev/^([a-z]).*/$1/`（在 `derive/^(.*)$/\U$1/` 之前）与大写行 `#- abbrev/^([A-Z]).*/$1/`（在 derive 之后）。Jime T9 左列点选按 fcitx5 约定回写「首字母 + 分隔符」（如 `g'`），引擎认这个形态全靠小写缩写拼写；缺失时点选后该段无候选、组字错乱（每段缀原始数字）。**Jime 的恢复形态（经主机 librime 实测选定，见 rime-host/REPORT4.md）：只启用小写一行，且把它挪到 `derive/^(.*)$/\U$1/`（全大写化）之后；大写行保持官方注释原样。** 后置形态下 derive 先于 abbrev 执行，不会再派生大写缩写——这正是本适配的目的（大写缩写本就不需要）；而小写行若放在 derive 之前，会改变纯数字输入的音节切分（如 `45` 的组字由 `gj` 一段变 `g j` 两段）——后置后纯数字串的切分与候选和官方 18.1.6 原样完全一致，点选回写能力与双行恢复版逐项相同。换新版官方包时先 diff 这三行：若官方已启用小写缩写拼写，本适配自动失效、可从清单移除；仍是注释状态则按上述形态恢复（注意位置，不要原样解注释了事）。

5. **摘除 auto_phrase 无感造词过滤器**（2026-10-22 新增，第十六批）：官方 18.1.8 的 `wanxiang_lite.schema.yaml` 与 `wanxiang_english.schema.yaml` 在 `engine/filters` 注册了 `lua_filter@*wanxiang.auto_phrase`（无感造词，t9 未注册）。该过滤器挂提交通知后经 lua Memory 直接 `update_userdict` 写用户词典，不经过 Jime 禁学习门控唯一管辖的 native `Memory::OnCommit`（门控读运行时选项 `__no_personalized_learning` 提前返回），密码/无痕框内选词拼词会绕过门控造词落盘。Jime 适配将这两个方案的注册行整行删除（lua 文件本体仍随包保留、只是不再被引用）。代价：lite/english 两方案失去「无感造词」——逐字选词拼出的多字词不再自动进用户词典（正常整词上屏的学习路径不受影响）。守护：`WanxiangAutoPhraseGuardTest` 断言两适配源无启用的 auto_phrase 行；换新版官方包时若官方摘除该注册，本适配自动失效、可从清单移除。

6. **混合编码挂英文翻译器**（2026-11-08 新增，施工单 10 H1-1）：上游 `wanxiang_mixedcode.schema.yaml` 只有一个 `table_translator`（词典 `wanxiang_mixedcode`，即 `dicts/mixed`，1817 条全是 `A股`、`http://` 这类混合条目，**0 条纯英文词条**），打 `hello` 无候选——只加 schema_list 会交出一个打不出英文的“混输”方案。Jime 适配在引擎加 `table_translator@wanxiang_english`，并按 lite 的 `wanxiang_english:` 段原样接英文词典（`dictionary: wanxiang_english`，`user_dict: en`，`enable_completion: true`，`enable_sentence: false`，`initial_quality: 2.1`；lua 专属键 `english_spacing` 等未抄，mixedcode 不加载 super_english）。守护：`WanxiangMixedcodeGuardTest` 断言翻译器与词典段都在；换新版官方包时若官方给 mixedcode 接了英文词典，本适配自动失效、可从清单移除。

## 历史教训

2026-10-19 换官方 18.1.5 包时曾因整替未保留上述适配连出三轮回归预览版（方案消失、九宫格变全键盘、面板开关失效）。此后换包一律：先查 rime-wanxiang 有无新版，再以官方 lite zip 为基底覆盖本目录五文件重打包，最后逐项验包。
