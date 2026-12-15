# 实验复现

[项目报告](../REPORT.md) · [标注清单](../benchmarks/cases.tsv) · [原始 CSV](../benchmarks/results.csv)

## 环境与命令

记录环境为 macOS arm64、Corretto 17.0.21.1、Gradle 9.7.1、Tai-e 0.5.4、Z3 4.15.4。另在 Linux arm64 的 Temurin 17 容器中核对了 40 组主样例和 3 组历史模型的分类，全部匹配且没有未决警告。40 组主样例的两维反例成本也一致。Python 3 仅用于验收和汇总，不参与求解。

```sh
./gradlew clean prepare test
./diffwitness bench benchmarks/cases.tsv out/repeat.csv 1000 42
python3 scripts/summary.py out/repeat.csv
python3 scripts/verify.py
```

脚本检查 11 种 CLI 情形，包括禁用共享、忽略写入、缩小循环预算和各类退出码，还会独立复跑 40 组程序。Gradle 测试套件另有 57 项，包括对生成的 35 份 JUnit 源码执行的 70 次内嵌测试。每份测试在旧实现上必须通过，在新实现上必须出现 JUnit 断言失败。编译失败、运行环境故障和直接抛出的意外异常都不能冒充断言失败。

## 复现四个研究问题

在根目录运行，建议使用 Python 3.9 以上。若 repeat.csv 已存在，请为 bench 选择新文件名，或在命令末尾显式追加 `--force`。下列 study 任务重新计算实验，独立写入 build/study，不读取仓库内的实验答案。

```sh
./gradlew study
python3 scripts/study.py build/study out/repeat.csv
python3 scripts/history.py
```

| 研究问题 | 数据与检查 |
| --- | --- |
| RQ1 | [exhaustive.csv](../benchmarks/study/exhaustive.csv) 统计每题的输入数、分区数、检出的分区与类别组合数以及最小成本。独立 JVM 穷举与符号结果逐项比较，任何不一致都会令任务失败。 |
| RQ2 | [ablation.csv](../benchmarks/study/ablation.csv) 中 1 表示命中，0 表示在界内未检出。四列依次为完整、仅独立数组、忽略写入和同时关闭两项。发现警告即中止。 |
| RQ3 | [seeds.csv](../benchmarks/study/seeds.csv) 每行对应一题与一个基础种子。记录均匀和边界偏置两种方法的输入 L1、归零后 L1 与尝试次数，−1 表示未命中。统计 0–19 号种子，42 单独与 bench 校对。 |
| RQ4 | [三次历史修复](../benchmarks/history/README.md)独立于主表。默认分析模型，另运行 `python3 scripts/history.py --upstream` 可下载、核验并执行六份固定摘要的上游源文件。 |

边界偏置基线针对每个整数独立选择均匀抽样或特殊值抽样，概率各半。特殊值包括 0、±1、±10000、两版十进制常量及其相邻值，按域截断后排序去重。常量通过正则提取，限本组简单源码。归零后处理依次尝试将各标量和每个独立数组的元素置零，若仍存在差异则保留。它不改变长度或别名。配对中位数以命中的“程序 × 种子”为单位。运行 `python3 scripts/study.py` 可直接核对仓库内的数据。

## 基准设置

每个文件仅定义一个类，入口为 `run`。清单用制表符分隔类名、组别和人工预期。两个目录内的同名程序构成一对。预期标签用于对照，符号执行算法只接收两个程序和边界参数。给定 seed 42，每组的随机种子为 `42 ^ caseName.hashCode()`，避免组间执行顺序改变输入流。

每次随机尝试先均匀选择一种引用关系，再均匀生成各独立数组的长度和每个整数。两版接收内容相同且保持引用关系的独立副本。命中首个差异即停止，每组最多 1000 次。随机方法与符号方法使用相同的可观察量。基准程序在输入范围内终止，未给随机执行设置挂起保护。请勿把未知或不终止的程序加入批量运行。

## 如何读取结果

| 字段 | 解释 |
| --- | --- |
| expected / observed | 人工标签与分析结果。差异按异常类型、返回值、数组写入的顺序分类 |
| queries / warnings | Z3 调用次数与不同警告的数量 |
| solver_ms | 整次比较的墙钟时间，含路径探索、求解、反例缩小和 JVM 回放，按毫秒截断 |
| cells / l1 | 去重后的数组元素数、所有输入数字的绝对值之和 |
| random_hit / trials / random_ns | 是否命中、实际尝试次数、随机阶段耗时（纳秒） |
| random_cells / random_l1 | 随机方法首次命中的输入成本。两种方法均用 -1 表示没有反例 |
| replay_pairs / first_verified_ns | 回放的输入组数和首个通过 JVM 验证的反例耗时（纳秒，含该分区的缩小步骤，无解为 -1） |
| seed / budget | 基础随机种子、每组最多尝试次数 |

双方共用批量编译和 IR 准备，这段时间未计入比较。符号方法在每个命中的分区和观察类别下回放一对程序，随机方法每次尝试执行两版。求解次数不能直接当作程序运行次数。随机抽样不包含最小化，时间比较反映的是整套工具的开销。不同机器上耗时和同成本反例的具体取值可能不同。

## 独立复现别名对照

```sh
./diffwitness compare examples/shared-buffer/before/Buffer.java examples/shared-buffer/after/Buffer.java --method adjust --report out/all/report.html
./diffwitness compare examples/shared-buffer/before/Buffer.java examples/shared-buffer/after/Buffer.java --method adjust --distinct --report out/distinct/report.html
./diffwitness compare examples/shared-buffer/before/Buffer.java examples/shared-buffer/after/Buffer.java --method adjust --ignore-writes --report out/no-writes/report.html
```

第一组产生数组变化，后两组在各自的观察范围内没有检出差异。可以把第一组输出的 RegressionTest.java 放进带有 JUnit Jupiter 5 的测试目录，与两个版本的 Buffer.java 分别编译运行。

## 容器交叉检查

使用 [README](../README.md) 中的构建命令准备本机架构的镜像。以下两次容器运行相互独立，不需要网络。它们在标准输出中列出分类及警告。上游未修改源码的独立回放由宿主机上的 history.py 完成。

```sh
docker run --rm --network none --hostname localhost diffwitness:local bench benchmarks/cases.tsv out/main.csv 1000 42
docker run --rm --network none --hostname localhost diffwitness:local bench benchmarks/history/cases.tsv out/history.csv 1000 42
```
