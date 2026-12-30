# Build and packaging

[Docs](README.md) · [Operating the controller](OPERATIONS.md)

## Host build

[VERSION](../VERSION) supplies the Gradle artifact version, the Java build information and the CMake native version. Rebuild all bundled libraries together after an upgrade.

Run Gradle with a full JDK 21. The wrapper uses the Java 8 toolchain to build the Java sources, source-vendored decompilers and target bridge. Install both JDKs. Use `sh gradlew -q javaToolchains` to confirm discovery. If needed, set `org.gradle.java.installations.paths` to the JDK directories in your local Gradle properties.

The JDK 8 installation supplies `tools.jar` and the JNI/JVMTI headers. Building requires CMake 3.20 or later and a C++17 toolchain. CMake is not required to run the controller.

| Host | Compiler | Command |
| --- | --- | --- |
| Windows x64 | Visual Studio C++ desktop workload and Windows SDK | `.\gradlew.bat build` |
| Linux x64 | GCC or Clang, Make or Ninja | `sh gradlew build` |
| macOS | Xcode command line tools, codesign | `sh gradlew build` |

Gradle invokes CMake to configure, build, and install the native library. Use `-Pcmake=/path/to/cmake` for a non-default executable. The host library goes into `build/native-install/natives/<os>-<arch>/`. The executable is `build/libs/JVMRTDP-3.1.0.jar`. The lighter `jvmrtdp-3.1.0-library.jar` relies on external dependencies. `publishAgentNative` copies host output to `natives/<os>-<arch>/`. Keep the Java code and libraries from the same revision.

To build only the native library, run the following commands from the repository root. Set `JAVA_HOME` to the JDK root for the target platform. CMake consumes the JNI/JVMTI headers; the JVM provides the function tables at runtime.

```sh
cmake -S . -B build/manual -DCMAKE_BUILD_TYPE=Release
cmake --build build/manual --config Release --parallel
cmake --install build/manual --config Release --prefix build/manual-install
```

<a id="portable"></a>
## Windows-to-Linux x64 cross-compilation with Zig

Install Zig and Ninja on Windows. Supply Linux JDK headers including `include/linux/jni_md.h`. The following PowerShell example copies the headers from an Ubuntu WSL distribution with a full JDK. If a Linux JDK is already extracted on Windows, skip the copy and point `-PzigLinuxJdk` at its root.

Run these commands in the Windows repository root. WSL must be able to access the working directory, and `javac` must be available from the Linux JDK. The `clean` task removes the headers copied into `build`; copy them again afterward or keep them outside the build directory.

```powershell
zig version
ninja --version
wsl.exe -d Ubuntu -- bash -lc 'set -eu; jdk=$(dirname $(dirname $(readlink -f $(command -v javac)))); mkdir -p build/cross-jdk/linux-x86_64; cp -R "$jdk/include" build/cross-jdk/linux-x86_64/'
.\gradlew.bat build "-PzigLinuxJdk=build/cross-jdk/linux-x86_64"
jar tf build/libs/JVMRTDP-3.1.0.jar | Select-String '^natives/'
```

The [Zig toolchain](../cmake/zig-linux.cmake) targets x86_64 Linux with glibc 2.28. It does not target musl. `build/cmake/zig-linux` has its own compiler cache. Expected resources in the same JAR are

```text
natives/windows-x86_64/jvmrtdp-agent.dll
natives/linux-x86_64/libjvmrtdp-agent.so
```

For separately built libraries, use `-PextraNatives=/absolute/path/to/natives`. The directory contains platform subdirectories, for example `macos-aarch64/libjvmrtdp-agent.dylib`. Duplicate native resource paths are rejected. A subsequent ordinary `build` only includes host resources. Preserve the portable artifact or supply the properties on every release build.

You can combine `-PzigLinuxJdk` and `-PextraNatives`. Include only missing platforms in the extra directory to avoid duplicate resource paths. Packaging synchronizes the resources on every build; omitting these properties restores the host-only package.

<a id="macos"></a>
## macOS: Architecture, signing and distribution

Build each architecture on a Mac with the matching JDK and SDK. CMake maps Apple `arm64` to `macos-aarch64` and Intel to `macos-x86_64`. The **target JVM architecture** decides which library to load, including when running through Rosetta. A single CMake build produces one architecture. Collect signed outputs using `-PextraNatives`.

Local development uses ad hoc signing (`codesign --sign -`) by default. For distribution, pass a Developer ID Application identity available in your keychain to Gradle. Keep signing credentials in the keychain; do not strip, modify, or merge the library after signing.

```sh
security find-identity -v -p codesigning
sh gradlew build "-PmacSigningIdentity=Developer ID Application: Example Company (TEAMID)"
lib=build/native-install/natives/macos-aarch64/libjvmrtdp-agent.dylib
codesign --verify --strict --verbose=2 "$lib"
codesign -dv --verbose=4 "$lib"
shasum -a 256 "$lib"
unzip -p build/libs/JVMRTDP-3.1.0.jar natives/macos-aarch64/libjvmrtdp-agent.dylib | shasum -a 256
```

The two digests must match. A standalone build accepts `-DJVMRTDP_SIGN_IDENTITY=...`. Build the default CMake target before installing so that `signAgent` runs. An ad hoc signature has no Team ID. With [Apple library validation](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.security.cs.disable-library-validation), a hardened host may require Apple or matching Team ID signatures. Verify the actual JVM host policy. A valid Developer ID signature alone does not guarantee loading. For external distribution follow [Apple's notarization workflow](https://developer.apple.com/documentation/security/notarizing-macos-software-before-distribution).

If the host enforces library validation, check its Team ID against the library's signature. Consult the host maintainer when the policy cannot be satisfied. Do not disable SIP or re-sign third-party JVMs. macOS build, signing, and runtime behavior still require validation on actual hardware; see [verification](ARCHITECTURE.md#verification).
