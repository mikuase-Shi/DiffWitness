# 三次真实修复的双重验证

[返回报告](../../REPORT.md) · [提交与 SHA-256](sources.json) · [复跑脚本](../../scripts/history.py)

选取 TheAlgorithms/Java 中可以独立编译、行为变化可观察的三个修复。这里的 Java 文件是为本项目独立编写的受限模型。先在模型上求反例，再把同一输入传给修复前后的原始类。每侧的实际观察值必须与模型一致。六个原始文件按固定提交获取，校验摘要后在临时目录分别编译，未修改源码。仓库中只收录模型和验证脚本。

| 案例与上游修复 | 原始源码 | 这次实际输入 | 旧版观察值 | 新版观察值 |
| --- | --- | --- | --- | --- |
| [AbsoluteMax #6144](https://github.com/TheAlgorithms/Java/commit/30d0c064a7723f2c1e0dc485eefd31d747e1497a) | [旧](https://github.com/TheAlgorithms/Java/blob/5454e2ff626547eaac3edad1d1459f6bf5ca7e7f/src/main/java/com/thealgorithms/maths/AbsoluteMax.java) · [新](https://github.com/TheAlgorithms/Java/blob/30d0c064a7723f2c1e0dc485eefd31d747e1497a/src/main/java/com/thealgorithms/maths/AbsoluteMax.java) | `[-1,1]` | 返回 −1 | 返回 1 |
| [TimSort #3050](https://github.com/TheAlgorithms/Java/commit/550adb22870647524516e404ceae974d98e1c764) | [旧](https://github.com/TheAlgorithms/Java/blob/f9b788f7f46c0432e95f7116987d14937953729c/src/main/java/com/thealgorithms/sorts/TimSort.java) · [新](https://github.com/TheAlgorithms/Java/blob/550adb22870647524516e404ceae974d98e1c764/src/main/java/com/thealgorithms/sorts/TimSort.java) | `[1,0]`，排序区间 [1,1] | 数组变为 [0,1] | 数组保持 [1,0] |
| [Fibonacci #709](https://github.com/TheAlgorithms/Java/commit/dda712c0c7a77f80390dfd8caab14fb1a2480225) | [旧](https://github.com/TheAlgorithms/Java/blob/2b3e82fd4c76a5b9475521154f65baa86e24250c/Dynamic%20Programming/Fibonacci.java) · [新](https://github.com/TheAlgorithms/Java/blob/dda712c0c7a77f80390dfd8caab14fb1a2480225/Dynamic%20Programming/Fibonacci.java) | `n = 0` | 返回 1 | 返回 0 |

## 提取范围

- [AbsTie](after/AbsTie.java) 固定两个元素，将可变参数展开为两个整数，在默认输入域内用符号分支求绝对值。修复让绝对值相同时较大的原值胜出。没有覆盖空数组和更多元素。
- [SortSlice](after/SortSlice.java) 只保留插入排序子过程，长度为 2 或 3，调用范围固定为下标 1 到末尾。原始实例方法用反射调用。旧版误排了整个数组，新版遵守左边界。没有验证完整 TimSort 流程或任意右端点。
- [FibZero](after/FibZero.java) 仅考虑 0 到 5，取消记忆化缓存，保留递推和基例。上游验证在新 JVM 中反射调用私有 fibMemo。没有覆盖另一种自底向上的实现。域外两版都使用同一哨兵值。

## 复跑

在仓库根目录执行以下命令。最后一行会通过 curl 联网下载并执行固定摘要的第三方 Java 源码，仅在信任上游时运行。缓存位于 build/history-sources。普通测试和本地模型分析均无需访问该仓库。

```sh
./gradlew prepare
python3 scripts/history.py
python3 scripts/history.py --upstream
```

同成本输入可能不同。断言比较本次求得的反例与上游输出，不依赖特定符号模型的选择。三次验证支持这些具体反例的可迁移性，无法证明模型在所有输入上忠实于原程序。已知修复会使旧行为断言失败，这正好展示了工具如何定位行为变化。开发者仍需根据需求决定保留哪种行为。
