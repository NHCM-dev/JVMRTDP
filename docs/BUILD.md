# Build and packaging · 构建与打包

[Docs](README.md) · [Operating the controller](OPERATIONS.md)

## Host build · 本机构建

[VERSION](../VERSION) supplies the Gradle artifact version, the Java build information and the CMake native version. Rebuild all bundled libraries together after an upgrade.

Run Gradle with a full JDK 21. The wrapper uses the Java 8 toolchain to build the Java sources, source-vendored decompilers and target bridge. Install both JDKs. Use `sh gradlew -q javaToolchains` to confirm discovery. If needed, set `org.gradle.java.installations.paths` to the JDK directories in your local Gradle properties.

用完整 JDK 21 启动 Gradle，另装 JDK 8 提供 Java 8 编译器、`tools.jar`、JNI 和 JVMTI 头文件。需要 CMake 3.20+ 与 C++17 工具链。控制端运行时不需要 CMake。

| Host | Compiler | Command |
| --- | --- | --- |
| Windows x64 | Visual Studio C++ desktop workload and Windows SDK | `.\gradlew.bat build` |
| Linux x64 | GCC or Clang, Make or Ninja | `sh gradlew build` |
| macOS | Xcode command line tools, codesign | `sh gradlew build` |

Gradle invokes CMake configure, build and install. Use `-Pcmake=/path/to/cmake` for a non-default executable. The host library goes into `build/native-install/natives/<os>-<arch>/`. The executable is `build/libs/JVMRTDP-3.0.0.jar`. The lighter `jvmrtdp-3.0.0-library.jar` relies on external dependencies. `publishAgentNative` copies host output to `natives/<os>-<arch>/`. Keep the Java code and libraries from the same revision.

只编译原生库时，在仓库根目录执行下列命令。`JAVA_HOME` 应指向目标平台的 JDK 根目录。CMake 仅读取头文件，运行时由 JVM 提供 JNI/JVMTI 函数表。

```sh
cmake -S . -B build/manual -DCMAKE_BUILD_TYPE=Release
cmake --build build/manual --config Release --parallel
cmake --install build/manual --config Release --prefix build/manual-install
```

<a id="portable"></a>
## Windows → Linux x64 with Zig · 双平台 JAR

Install Zig and Ninja on Windows. Supply Linux JDK headers including `include/linux/jni_md.h`. The following PowerShell example copies the headers from an Ubuntu WSL distribution with a full JDK. If a Linux JDK is already extracted on Windows, skip the copy and point `-PzigLinuxJdk` at its root.

在 Windows 仓库根目录运行。WSL 必须能访问当前工作目录，`javac` 应位于 Linux JDK 的 `bin` 目录。`clean` 会删除 `build` 里的头文件副本，执行后需重新复制，或将头文件放在构建目录外。

```powershell
zig version
ninja --version
wsl.exe -d Ubuntu -- bash -lc 'set -eu; jdk=$(dirname $(dirname $(readlink -f $(command -v javac)))); mkdir -p build/cross-jdk/linux-x86_64; cp -R "$jdk/include" build/cross-jdk/linux-x86_64/'
.\gradlew.bat build "-PzigLinuxJdk=build/cross-jdk/linux-x86_64"
jar tf build/libs/JVMRTDP-3.0.0.jar | Select-String '^natives/'
```

The [Zig toolchain](../cmake/zig-linux.cmake) targets x86_64 Linux with glibc 2.28. It does not target musl. `build/cmake/zig-linux` has its own compiler cache. Expected resources in the same JAR are

```text
natives/windows-x86_64/jvmrtdp-agent.dll
natives/linux-x86_64/libjvmrtdp-agent.so
```

For separately built libraries, use `-PextraNatives=/absolute/path/to/natives`. The directory contains platform subdirectories, for example `macos-aarch64/libjvmrtdp-agent.dylib`. Multiple builds of the same path are rejected. A subsequent ordinary `build` only includes host resources. Preserve the portable artifact or supply the properties on every release build.

可以同时使用 `-PzigLinuxJdk` 和 `-PextraNatives`。额外目录只放缺少的平台，避免重复。每次打包都会同步资源，未指定时将恢复本机版本。

<a id="macos"></a>
## macOS · 架构、签名与分发

Build each architecture on a Mac with the matching JDK and SDK. CMake maps Apple `arm64` to `macos-aarch64` and Intel to `macos-x86_64`. The **target JVM architecture** decides which library to load, including when running through Rosetta. A single CMake build produces one architecture. Collect signed outputs using `-PextraNatives`.

本地开发默认用 `codesign --sign -` 临时签名。正式发行时，把钥匙串中可用的 Developer ID Application 身份交给 Gradle。私钥和凭据留在钥匙串，签名后不要再 strip、修改或合并该文件。

```sh
security find-identity -v -p codesigning
sh gradlew build "-PmacSigningIdentity=Developer ID Application: Example Company (TEAMID)"
lib=build/native-install/natives/macos-aarch64/libjvmrtdp-agent.dylib
codesign --verify --strict --verbose=2 "$lib"
codesign -dv --verbose=4 "$lib"
shasum -a 256 "$lib"
unzip -p build/libs/JVMRTDP-3.0.0.jar natives/macos-aarch64/libjvmrtdp-agent.dylib | shasum -a 256
```

The two digests must match. A standalone build accepts `-DJVMRTDP_SIGN_IDENTITY=...`. Build the default CMake target before installing so that `signAgent` runs. An ad hoc signature has no Team ID. With [Apple library validation](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.security.cs.disable-library-validation), a hardened host may require Apple or matching Team ID signatures. Verify the actual JVM host policy. A valid Developer ID signature alone does not guarantee loading. For external distribution follow [Apple's notarization workflow](https://developer.apple.com/documentation/security/notarizing-macos-software-before-distribution).

目标应用启用库验证时，先核对实际宿主与动态库的 Team ID。无法满足签名要求时请联系宿主维护者。不要关闭 SIP 或改签第三方 JVM。当前 macOS 构建、签名和运行都需要实机验证，验收步骤见[测试说明](ARCHITECTURE.md#verification)。
