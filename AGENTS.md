# Sin30° — 发行树工程契约（AGENTS.md）

> 本文件是本仓库的唯一工程契约。`CLAUDE.md` 只是入口镜像，冲突以本文件为准。

## 1. 这是什么

Minecraft **1.20.1 / Forge 47.4.20 / Java 17 / Mojmap** 的客户端载荷，产物只有两件：

| 产物 | 来源 | 说明 |
|---|---|---|
| `sin30°.jar` | `jar` 任务 → 混淆链 | 载荷本体；由原生侧（DLL 内嵌 / `-agentpath` / 远程线程）解密后定义到游戏类加载器。单独 `-javaagent` 只提供 `Instrumentation`，不会启动模块 |
| `sin30°.dll` | `native/dll`（CMake） | 原生载荷，内嵌 ChaCha20 加密的 JAR，导出 `Sin30Attach` / `Agent_OnAttach` / `Agent_OnLoad` 三个入口 |

- 包名 `client.sin30`；Java 侧用自研 ASM patch 框架 `asm/patchify`（不是 Mixin）。
- **本树没有 GUI 注入器**：`native/loader/`、`design/`、Qt 依赖、`sin30°.exe` 相关任务与脚本全部不存在。
- **单一版本**：模块数固定 **67**，源码即最终形态。不存在第二套源码，也没有构建期源码重写，不要引入。
- **三个入口、一条链**：`sin30°.dll` 导出 `Sin30Attach`（注入器远程线程）、`Agent_OnAttach`（晚期 attach：Attach API / `jcmd` / LoadLibraryW）与 `Agent_OnLoad`（`-agentpath` 启动期加载）。`Agent_OnLoad` 里**不要**直接碰 VM——HotSpot 此时还没发布 primordial 线程的 TLS，`GetEnv` 会 0xC0000005 崩在 `jvm.dll`；正确做法是把 attach 延后到 VM 就绪（`agent.cpp` 的 `deferred_launcher_attach` 等 1500ms）。DllMain 的 worker 会先让 launcher 认领 bootstrap（`launcher_entry_owned()` 轮询 1s）再决定是否自己 attach，避免两条路径抢同一个 JVM。

## 2. 单一版本（重要）

本仓库只有一套源码、一个版本、一种产物形态：**67 个模块，`sin30°.jar` + `sin30°.dll`**。

## 3. 目录

| 路径 | 内容 |
|---|---|
| `src/sin30/java/client/sin30/modules/` | 模块基类 + **67** 个模块实现 |
| `src/sin30/java/client/sin30/patch/` | 32 个 ASM patch 类 |
| `src/sin30/java/client/sin30/event/` | 事件总线 + 38 个事件类 |
| `src/sin30/java/client/sin30/gui/` | `click/`（ClickGUI）、`panel/`（第三人称面板） |
| `src/sin30/java/client/sin30/hud/` | HUD 渲染、布局、记分板、水印 |
| `src/sin30/java/client/sin30/render/` | ESP(7)、shader(6)、渲染后端 |
| `src/sin30/java/client/sin30/manager/` | `ModuleManager`、`RuntimeConfig`、`SessionManager` 等 |
| `src/sin30/java/client/sin30/account/` | 账号会话桥接（依赖原生 DLL 的会话） |
| `src/sin30/java/asm/patchify/` | 注解 + Agent + Transformer + patch 注册 |
| `native/dll/` | `sin30°.dll`：DllMain、attach、JVM 附着、JAR 解包解密、类加载桥、HWID、模块隐藏 |
| `native/dll/tests/` | CTest：`Sin30ImageTests` / `Sin30HardwareTests` / `Sin30ModuleHideTests` |
| `native/common/chacha20.h` | 载荷与 JAR 的加解密 |
| `native/tools/payload_cipher/` | 构建期加密工具（不进 dist） |
| `tools/Generate-ModuleInventory.ps1` | 静态解析 `ModuleManager` 生成 67 项清单 |
| `tools/zkm_probe.ps1` | ZKM 配置探测 |
| `Verify-Artifacts.ps1` | 产物离线自检（见第 7 节） |
| `Build.ps1` | 构建入口 |

## 4. 模块系统

- 基类 `client.sin30.modules.Module`，构造 `super("Name", Category.XXX)`；设置靠反射扫 `Setting<?>` 字段；事件方法用 `@EventTarget`，启用/禁用自动注册/注销。
- 注册点在 `manager/ModuleManager#initModules()`，顺序即 ClickGUI 顺序。
- 分类：COMBAT / MOVEMENT / PLAYER / RENDER / GHOST / WORLD / MISC。
- 清单权威来源：`build/verification/module-inventory.json`（构建期生成），`Verify-Artifacts.ps1` 断言恰好 **67** 项。

| 分类 | 数量 | 模块 |
|---|---:|---|
| Combat | 10 | AntiBots, AntiKB, AutoSword, AutoThrow, Backtrack, Criticals, CrystalAura, Displace, FakeLag, KillAura |
| Ghost | 7 | AimAssist, AutoClicker, SafeWalk, NameProtect, BlockIn, AutoProtectBed, LegitTelly |
| Misc | 2 | IQBoost, HWID Spoof |
| Movement | 10 | GuiMove, MovementFix, NoDelay, Sprint, EntitySpeed, FastWeb, ClickTP, Fly, NoSlow, Scaffold |
| Player | 11 | AutoMLG, AutoWeb, ChestStealer, GhostHand, Helper, InvManager, MidPearl, NoFall, NoRotate, ShiftDrag, Stuck |
| Render | 18 | clickgui, GlowESP, ChestESP, BedESP, hud, TargetHUD, Projectiles, Orbit Particles, FPSEdit, Freecam, FullBright, NoAttackCooldown, NoBlinded, NoCamClip, NoFov, NoHurtCam, OldHitting, ScoreBoard |
| World | 9 | FastPlace, GrimDisabler, Disabler, AntiStaff, AutoTools, Nuker, Reconnect, Teams, PacketBreak |

## 5. 混淆管线

```text
compileJava -> jar -> reobfJar(Mojmap -> SRG)
  -> obfuscateClasses（ASM 类名/包名随机化，同时刷新 bridge FQCN）
  -> zkmObfuscate（ZKM 27）+ verifyObfuscatedPayload
  -> [可选] jnicObfuscate（默认 none）
  -> stageNativeJar（复制为 native/sin30°.jar）
  -> configureNative / buildNative（CMake + payload_cipher 加密内嵌）
  -> packageDist（jar + dll 进 distDir）
```

- ZKM 参数（`obfuscation.gradle` 生成 `build/obfuscation/zkm/sin30.zkm`）：`encryptStringLiterals=enhanced`、`obfuscateFlow=aggressive`、`exceptionObfuscation=heavy`、`encryptIntegerConstants=aggressive`、`encryptLongConstants=normal`、删行号/参数名/局部变量名。
- **成员与参数改名对所有类关闭**：patch 框架、原生桥 `GameLoaderBridge`/`ModuleInit.load` 依赖稳定签名。放开前必须收窄契约前缀并跑真机验证。
- `build/rename-mapping.txt` 只对应当次构建；崩溃栈必须配同一次构建的映射才有意义。
- 载荷加密默认开启：密钥是 `native/CMakeLists.txt` 的 `SIN30_PAYLOAD_KEY/NONCE`、`SIN30_JAR_KEY/NONCE`，`payload_cipher` 加密并做 round-trip 校验，明文副本落在 `native/build/dll/sin30°.jar.plain` 仅用于自检。改密钥只改 cache，不要手改生成物。

## 6. 构建

```powershell
.\Build.ps1                               # build\dist
.\Build.ps1 -DistDir build\dist-release   # 旧 DLL 被占用时换目录
.\Build.ps1 -Clean                        # 会清空整个 build\
```

**必须的环境**

| 项 | 要求 |
|---|---|
| `JAVA_HOME` | JDK **17**（JDK 21/25 下 Lombok/ZKM 会炸）。未设时回退到 `.dependencies/temurin-17.0.20+8` |
| MSVC | Visual Studio 2022，「使用 C++ 的桌面开发」+ CMake 组件 |
| `GRADLE_USER_HOME` | 可选，指到一个已有的 Gradle 缓存目录，能省去重复下载 ForgeGradle / ZKM |
| `TMP` / `TEMP` | 若在受限沙箱里构建，指到工作区内；`ctest` 需要可写的临时目录 |
| 网络 | 首次要下载 ForgeGradle / MCP 映射 / ZKM 27 |

`Build.ps1` 的链路：`gradlew dll` → `Generate-ModuleInventory` → 刷新 dist 的 inventory → `ctest` → `Verify-Artifacts` → 写 `verification.json` → 打包 `build/sin30°-Windows-x64-<distLeaf>.zip`。

vcpkg 是可选的：找到就用它的工具链（保持历史 CRT triplet），找不到直接走 MSVC 默认，DLL 不依赖任何 port。

### 已知环境坑

1. PowerShell 5.1 无 heredoc；多行信息先写文件再 `-F`。
2. **UTF-8 无 BOM 的 `.ps1` 在 PS 5.1 下按 GBK 解码**，脚本里的 `°` 会变成 `掳` 并让路径失效。脚本要么保持纯 ASCII（推荐，`Build.ps1` 就是这样用 `[char]0x00b0` 拼名字），要么写 BOM。
3. `ctest` 需要完整权限（`Sin30HardwareTests` 走 WMI）。
4. 工作区内启动的可执行文件受沙箱围栏限制外部写入 → 诊断程序从 `%TEMP%` 跑。
5. `-Clean` 会连已验证的 `dist-*` 一起删。
6. 直接跑 `gradlew.bat` 时工作目录必须是仓库根，否则报 `Task 'xxx' not found in root project`。

## 7. 产物自检（Verify-Artifacts.ps1）

按顺序断言，任一失败即非零退出：

1. `dist\sin30°.jar`、`dist\sin30°.dll` 存在且大小合理；
2. `module-inventory.json` 恰好 67 项；
3. JAR 清单含 `Premain-Class`、`Agent-Class`、`Can-Retransform-Classes: true`；
4. DLL 内不含明文 JAR（只有 ChaCha20 密文）；
5. `native/build/dll/sin30°.jar.plain` 的哈希 == dist 里 JAR 的哈希（证明内嵌的就是发布的那个 JAR）；
6. dist 里没有任何 `.exe`。

## 8. 交付要求

- 每次改代码都要重新构建 **jar + dll**、跑 `ctest` 与 `Verify-Artifacts`，并在回复里给出产物路径、字节数与 SHA256。
- 旧产物被占用时用 `-DistDir` 换目录，不要删正在被使用的文件。
- 发布到 GitHub 时只带源码 + 文档 + `.gitignore`；`build/`、`.dependencies/`、`native/build/`、`native/sin30°.jar`、`ZKM_log.txt`、`ChangeLog.txt`、`hs_err_pid*.log` 都在忽略列表里。


```powershell
git add -A
git commit -m "提交说明"
git push origin master
```
