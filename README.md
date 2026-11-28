# Sin30°

为之前的布吉岛开发的forge1.20.1版本的热注入,现在布吉岛已经更新版本,所以将旧版本开源了。

## 快速使用

### 方式 A：用你自己的注入器手动映射 DLL

`sin30°.dll` 导出了 attach 入口，任何能做到「64 位、手动映射或 `LoadLibrary` 均可」的注入器都能用：

```text
1. 启动 64 位 Minecraft 1.20.1 + Forge 47.4.20，进入主菜单或世界
2. 把 sin30°.dll 注入 javaw.exe（目标必须是与 DLL 同为 x64 的 JVM）
3. 控制台/日志出现 sin30 ready: 67 modules; clickgui=RShift 即成功
4. 游戏内按 RShift 打开 ClickGUI
```

要求与注意：

- 目标 JVM 必须是 **64 位**、Java 17 或更高（与构建环境一致）。
- 手动映射要求载荷没有静态 PE TLS 目录；本 DLL 已按此约束构建。
- 入口线程必须先 `AttachCurrentThreadAsDaemon`（本 DLL 内部已完成），否则 HotSpot 的 `JavaThread::cast` 会空指针崩在 `jvm.dll`。
- 映射后 DLL 会被摘出 PEB 的模块链，游戏进程的模块列表里看不到它（这是设计行为，不是失败）。

### 方式 B：`-agentpath`（不需要注入器）

`sin30°.dll` 同时是标准 JVMTI agent，导出了 `Agent_OnLoad`（启动期加载）和 `Agent_OnAttach`（晚期 attach）。整条链和内嵌 JAR、`Instrumentation`、HWID 都走同一个入口，功能与方式 A 完全一致：

```bat
javaw -agentpath:"C:\path\to\sin30°.dll" <原启动参数>
```

注意：

- `-agentpath` 会在 VM 初始化期间调用 `Agent_OnLoad`，DLL 把真正的 attach 延后到 VM 就绪之后，因此 `%TEMP%\sin30.log` 里依次是 `Agent_OnLoad entry (-agentpath)` → `Agent_OnLoad accepted; attach deferred past VM init` → `deferred launcher attach` → `Entry thread attached to the JavaVM` → `Agent_OnAttach accepted; bootstrap thread started` → `Decrypted sin30°.jar`，最后是 `sin30 ready: 67 modules; clickgui=RShift`。
- `Agent_OnLoad` 里不能直接碰 VM（HotSpot 此时还没发布 primordial 线程的 TLS，`GetEnv` 会 AV 在 `jvm.dll`），所以别把它改成同步 attach。
- 路径含非 ASCII 字符时给整条参数加引号：`-agentpath:"E:\杂项\sin30°.dll"`。

### 方式 C：`-javaagent`（只提供 `Instrumentation`，不启动模块）

```bat
javaw -javaagent:"C:\path\to\sin30°.jar" -Djdk.attach.allowAttachSelf=true <原启动参数>
```

`sin30°.jar` 的清单带 `Premain-Class` / `Agent-Class` / `Can-Retransform-Classes: true`，挂上之后 `PatchAgent` 会把 `Instrumentation` 存进 `System.getProperties()["oz.instrumentation"]`，并打印 `agent attached, retransform supported = true`。

但它**不会启动那 67 个模块**：真正的启动入口 `client.sin30.dll.ClientInit.start` 只有原生侧会调用（DLL 的 `Agent_OnAttach → GameLoaderBridge.load → ModuleInit`），而这个 JAR 里没有 `mods.toml`，Forge 不会把它当 mod 加载，所以没人去调 `start`。在裸 JVM 上甚至更早失败：`PatchAgent` 依赖 Minecraft 运行时的 log4j，实测直接 `java.lang.NoClassDefFoundError: org/apache/logging/log4j/LogManager` 让 JVM 中止（`processing of -javaagent failed`）。要用这种方式自助引导，需要自己写一个 agent，在游戏类加载后按同一次构建的 `build/rename-mapping.txt` 解析混淆名再反射调用 `ClientInit.start`。

## 模块清单（67）

| 分类 | 数量 | 模块 |
|---|---:|---|
| Combat | 10 | AntiBots, AntiKB, AutoSword, AutoThrow, Backtrack, Criticals, CrystalAura, Displace, FakeLag, KillAura |
| Ghost | 7 | AimAssist, AutoClicker, SafeWalk, NameProtect, BlockIn, AutoProtectBed, LegitTelly |
| Misc | 2 | IQBoost, HWID Spoof |
| Movement | 10 | GuiMove, MovementFix, NoDelay, Sprint, EntitySpeed, FastWeb, ClickTP, Fly, NoSlow, Scaffold |
| Player | 11 | AutoMLG, AutoWeb, ChestStealer, GhostHand, Helper, InvManager, MidPearl, NoFall, NoRotate, ShiftDrag, Stuck |
| Render | 18 | clickgui, GlowESP, ChestESP, BedESP, hud, TargetHUD, Projectiles, Orbit Particles, FPSEdit, Freecam, FullBright, NoAttackCooldown, NoBlinded, NoCamClip, NoFov, NoHurtCam, OldHitting, ScoreBoard |
| World | 9 | FastPlace, GrimDisabler, Disabler, AntiStaff, AutoTools, Nuker, Reconnect, Teams, PacketBreak |

权威来源是构建产物里的 `module-inventory.json`（由 `tools/Generate-ModuleInventory.ps1` 静态解析 `ModuleManager` 生成），`Verify-Artifacts.ps1` 会断言数量为 67。

## 构建

### 环境

| 需要 | 说明 |
|---|---|
| JDK 17 | 必须 17（`jni.h` / `jvmti.h` 与 Gradle 工具链；JDK 21/25 下 Lombok/ZKM 会炸）。设 `JAVA_HOME`，或把 JDK 放到 `.dependencies/temurin-17.0.20+8` |
| Visual Studio 2022 | 需要「使用 C++ 的桌面开发」+ CMake 组件（`cl.exe`、`cmake.exe`、MSBuild 17） |
| 网络 | 首次构建会下载 ForgeGradle / MCP 映射 / ZKM 27 |

vcpkg **不再需要**：本树的原生部分只依赖 Windows SDK 与 JDK 头文件（Qt 依赖随注入器一起移除了）。

### 一条命令

```powershell
.\Build.ps1                              # 输出到 build\dist
.\Build.ps1 -DistDir build\dist-release   # 换输出目录（旧 DLL 被占用时用）
.\Build.ps1 -Clean                        # 注意：会清空整个 build\
```

链路：

```text
compileJava -> jar -> reobfJar(Mojmap->SRG) -> obfuscateClasses(ASM 类名随机化)
  -> zkmObfuscate(ZKM 27) -> verifyObfuscatedPayload -> stageNativeJar
  -> configureNative/buildNative(CMake) -> packageDist(jar + dll)
  -> Generate-ModuleInventory -> ctest -> Verify-Artifacts -> zip
```

也可以直接 `.\gradlew.bat dll --no-daemon`，但记得自己设 `JAVA_HOME`；`Build.ps1` 额外做了产物校验与打包。

### 产物

```text
build/dist/sin30°.jar            # 载荷本体（-javaagent 只能拿到 Instrumentation，见方式 C）
build/dist/sin30°.dll            # 原生载荷（内嵌加密 JAR；可注入，也可 -agentpath 直接挂）
build/dist/module-inventory.json # 67 个模块的分类与类名
build/dist/verification.json     # 本次构建的自检报告（哈希、模块数、断言结果）
```


## 原理摘要

- **三个入口，一条链**：`Sin30Attach`（注入器远程线程）、`Agent_OnAttach`（`-agentpath` 之外的所有晚期 attach）、`Agent_OnLoad`（`-agentpath`，延后到 VM 就绪）都汇到同一个 bootstrap：解析目标 JVM → `AttachCurrentThreadAsDaemon` → 解密并解包 JAR 到临时文件（JVMTI 需要真实路径）→ 类加载桥 → `ClientInit.start` → `Bootstrap.init()`（SRG）→ 注册 patch 并 retransform 目标类。
- **patch**：`asm/patchify` 在类加载期做 ASM 改写，32 个 patch 覆盖 `Minecraft`、`LocalPlayer`、`Connection`、`ClientPacketListener`、`LevelRenderer`、`GameRenderer`、`MouseHandler` 等。
- **混淆**：ASM 把类名/包名随机化 → `reobfJar` 转 SRG → ZKM 27（字符串增强加密、控制流、异常混淆、删除行号/参数名）。成员改名对所有类关闭，因为 patch 与原生桥依赖稳定签名；`build/rename-mapping.txt` 只对应当次构建，崩溃日志必须配同一次构建的映射。
- **载荷保护**：构建期用 `Sin30PayloadCipher` 把 JAR 用 ChaCha20 加密后以 RCDATA 内嵌；密钥是 `native/CMakeLists.txt` 的四个 cache 变量（`SIN30_JAR_KEY` / `SIN30_JAR_NONCE`），换密钥只需改 cache 后重建。

