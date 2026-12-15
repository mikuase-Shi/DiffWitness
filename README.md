# DiffWitness

**一次重构，返回值没变，调用方的数组却变了。** DiffWitness 比较同一个 Java 方法的两个版本，找出能复现行为变化的输入，交给真实 JVM 核对，再生成 JUnit 5 回归测试。

[中文项目报告](REPORT.md) · [算法与源码导航](docs/architecture.md) · [实验数据](benchmarks/results.csv) · [示例测试](docs/demo/RegressionTest.java)

## 用一个元素复现一次回归

[旧版](examples/shared-buffer/before/Buffer.java)在清空目标数组前暂存源元素。[新版](examples/shared-buffer/after/Buffer.java)省去临时变量，清空后才读取源元素。两个数组独立时，这个调整看起来完全合理。

如果调用方把同一个数组传入两次，例如 `Buffer.adjust(a, a)`，新版读到的就已经是零了。

| 输入 | 旧版 | 新版 |
| --- | --- | --- |
| 两个独立数组，初值都是 `[1]` | 返回 1，目标变为 `[2]` | 返回 1，目标变为 `[2]` |
| 同一个 `[1]` 传入两次 | 返回 1，数组变为 `[2]` | 返回 1，数组变为 `[1]` |

![共享数组示例的双侧源码、实际回放结果与回归测试](docs/demo/report.png)

## 快速运行

使用 macOS 或 Linux、JDK 17 和 POSIX shell。首次构建需要联网获取 Gradle 和 Maven Central 依赖。只分析可信、可以在本机运行的 Java 代码，工具会编译并直接执行待测方法。

```sh
git clone https://github.com/mikuase-Shi/DiffWitness.git
cd DiffWitness
./gradlew prepare
./diffwitness compare examples/shared-buffer/before/Buffer.java \
  examples/shared-buffer/after/Buffer.java --method adjust
```

输出中 `arg1 = arg0` 代表共享同一个对象。具体输入可能有同样小的其他解。

```text
JVM verified · MUTATION · arg0 = [1], arg1 = arg0
Before: return 1  arg0 = [2]  arg1 = [2]
After:  return 1  arg0 = [1]  arg1 = [1]
Requires shared arguments within these bounds.
```

打开 `out/report.html` 查看执行路径、输入、变化的下标和约束。程序同时写出 `out/result.json`。发现差异时才写出 `out/RegressionTest.java`，测试会以旧版行为为预期调用新版。可下载[离线报告](docs/demo/report.html)或直接阅读[示例 JSON](docs/demo/result.json)。

## 再试三个例子

```sh
./diffwitness compare examples/discount/before/Original.java examples/discount/after/Modified.java \
  --method discount --report out/discount/index.html
./diffwitness compare examples/guard/before/Lookup.java examples/guard/after/Lookup.java \
  --method read --report out/guard/index.html
./diffwitness compare examples/refactor/before/Total.java examples/refactor/after/Total.java \
  --method sum --report out/refactor/index.html
```

折扣例子命中 `100`。查表例子用空数组和下标 `0` 复现越界。求和例子在默认范围内未发现差异，追加 `--loops 0` 会得到 `UNKNOWN`。每组实验建议使用独立的输出目录，避免混淆前一次生成的测试。

| 结果 | 含义 |
| --- | --- |
| `DIFFERENT` | 找到了已回放的差异。默认退出码 0，加 `--fail-on-diff` 后为 1 |
| `NO_DIFF_WITHIN_BOUNDS` | 当前输入域、观察方式和支持范围内未发现差异，退出码 0 |
| `UNKNOWN` | 路径被截断、求解未决或遇到不支持的指令，且没有验证成功的差异，退出码 2 |

输入或执行错误退出码为 3。运行 `./diffwitness --help` 查看所有参数。修改工具源码后重新运行 `./gradlew prepare`。

## 使用范围

每个文件一个独立的 public 类，目标为同名、同签名、无重载的 public static 方法。最多 8 个参数，支持 `int` 和最多 3 个非空引用的 `int[]`，数组长度可以为零。入口返回 `int` 或 `void`。支持类内静态调用、递归、分支、循环和一维整数数组。对象字段、外部调用、异常捕获、多线程和任意项目依赖不在支持范围内。

默认输入值为 ±10000 以内，输入数组长度 0–4。每栈帧每条回边至多 8 次，额外调用深度 4。用 `--distinct` 约定参数数组互不共享，或用 `--ignore-writes` 只比较返回值和异常类型。完整边界见[报告](REPORT.md)。

## 运行验证

```sh
./gradlew test prepare
python3 scripts/verify.py
./diffwitness bench benchmarks/cases.tsv out/repeat.csv 1000 42
python3 scripts/summary.py out/repeat.csv
```

在仓库自带的 40 组程序上，DiffWitness 检出 32/32 组已知差异，8 组等价对照均未报告差异。固定种子的随机测试检出 23/32 组，运行开销更小。[实验设计、原始结果与局限](docs/experiments.md)

## Docker

先在宿主机用 Gradle 准备 Linux 依赖，再构建运行镜像。示例不需要容器联网。

```sh
./gradlew dockerStage
docker build -t diffwitness:local .
docker run --rm --network none --hostname localhost diffwitness:local compare \
  examples/shared-buffer/before/Buffer.java examples/shared-buffer/after/Buffer.java --method adjust
```

宿主机与容器 CPU 架构不同时，给 Gradle 指定 `-PlinuxCpu=x64` 或 `-PlinuxCpu=arm64`。需要保留报告时，可将可写目录挂载到 `/opt/diffwitness/out`，容器默认用户为 UID 10001。

[构建依赖](docs/dependencies.md) · [开发计划](PLAN.md) · [权利声明](LICENSE)
