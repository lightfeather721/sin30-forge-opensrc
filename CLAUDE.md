# CLAUDE.md

本仓库的工程契约在 **[AGENTS.md](AGENTS.md)**（同样会被自动加载）。本文件只保留必须立即遵守的硬规则，细节（目录表、模块清单、混淆参数、构建链路、踩坑）全部以 AGENTS.md 为准。

## 这是什么

Minecraft **1.20.1 / Forge 47.4.20 / Java 17 / Mojmap** 的客户端载荷发行树。产物**只有两件**：`sin30°.jar` + `sin30°.dll`。

## 硬规则

1. **只有一种版本**：源码即成品，模块 **67** 个，**不要**引入「构建期生成精简版源码」的流程。
2. **没有注入器**：`native/loader/`、Qt 依赖、`sin30°.exe` 一律不存在，构建也**只产 jar + dll**。不要在这里新增 EXE 产物或 GUI 工程。
3. **每次改代码后重新出 `sin30°.jar` + `sin30°.dll`，跑 `ctest` 与 `Verify-Artifacts.ps1`**，并在回复里给出产物路径、字节数、SHA256。旧产物被占用时用 `-DistDir` 换目录，不要删正在被使用的文件。
4. **只改 `src/sin30/java`**；没有 `src/main`、没有 `src/sin30Test`、没有 `build/release/java`。
5. **构建入口是本目录的 `Build.ps1`**：`.\Build.ps1 [-Clean] [-DistDir build\dist-x]`。JAVA_HOME 必须是 JDK 17，未设时脚本回退到 `.dependencies/temurin-17.0.20+8`。
6. **`.ps1` 要么纯 ASCII，要么带 UTF-8 BOM**：PS 5.1 按 GBK 解码无 BOM 的 UTF-8 脚本，`°` 会变 `掳` 并让路径失效。`Build.ps1`/`Verify-Artifacts.ps1` 用 `[char]0x00b0` 拼名字。
7. **`build/rename-mapping.txt` 只对应当次构建**；崩溃日志必须配同一次的映射。
8. **命名只用自己的**：不要引入其它客户端或社区项目的名字，注释、资源文件名、GLSL uniform、类名都算。
9. **提交**：`git add -A` → `git commit -m "…"` → `git push origin master`。不要提交 `build/`、`.dependencies/`、`native/build/`、`native/sin30°.jar`、`hs_err_pid*.log`、`ZKM_log.txt`、`ChangeLog.txt`、`*.zip`。

## 常见命令

```powershell
.\Build.ps1                                  # 出 build\dist\{jar,dll} + 自检 + zip
.\Build.ps1 -DistDir build\dist-release      # 换输出目录（旧文件被占用时）
.\Build.ps1 -Clean                           # 先清空整个 build\
.\gradlew.bat compileJava --no-daemon        # 只验编译（需自行设 JAVA_HOME=JDK17）
```

构建成功标志：`Build.ps1` 打印 `Verify-Artifacts: ok` 与两个产物的字节数/SHA256；进游戏后日志出现 `sin30 ready: 67 modules; clickgui=RShift`。
