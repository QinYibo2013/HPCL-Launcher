# Windows 实例引导程序

普通 Gradle 构建直接使用 Git 跟踪的 Windows x64 引导程序。重建或核对该文件需要 Python 3 和 Go 1.24.6。在仓库根目录运行以下命令，使用独立工具链时可传入 `--go /path/to/go`。

```sh
python3 config/instance/build.py --check
python3 config/instance/build.py
go test config/instance/main.go config/instance/main_test.go
./gradlew :HMCL:makeExecutables :HMCL:test :HMCLCore:test --no-daemon
```

Gradle 的 JDK 需包含 JavaFX。本次使用 Zulu FX 21。Windows 使用 `gradlew.bat`。启动器产物位于 `HMCL/build/libs`。把已导出实例的绝对路径放入 `HPCL_TEST_PACKAGE` 后运行上述 Go 测试，会额外检查默认实例载荷。Go 测试在构建机上运行，Windows 冷启动需单独验证。
