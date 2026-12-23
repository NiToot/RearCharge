# Compile-time Xposed API

`libxposed-api-101.0.1.jar` is the unmodified `classes.jar` from
[io.github.libxposed:api:101.0.1](https://repo.maven.apache.org/maven2/io/github/libxposed/api/101.0.1/api-101.0.1.aar)
([Apache 2.0](LICENSE.libxposed)). LSPosed provides the API at runtime. Only Java
types are needed for compilation with this project's SDK 35. No code from the
API JAR is packaged into the APK.

To reproduce, download the AAR, verify its SHA-256 against Maven Central, extract
`classes.jar` and rename it to `libxposed-api-101.0.1.jar`.

| File | SHA-256 |
| --- | --- |
| api-101.0.1.aar | `31ef4bd9d8e783354c0706ec29e5bd421011e73d20dbb01e08e9cf2658ba6047` |
| libxposed-api-101.0.1.jar | `2421b40ad9a0015731a1399fd547c7132ad73491a6b6864ce9c9f3d1bbf0a120` |
