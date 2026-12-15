# DiffWitness 交付计划

目标是让 Java 开发者在重构小型数值方法后，能复现一次具体的行为变化。

1. 验证独立构建。使用公开发布的 Tai-e 与 Z3，两个版本分别编译和加载，支持同名类。
2. 建立有界符号执行。共享初始输入，独立维护堆与调用栈，比较返回值、异常类型和参数数组最终内容。报告截断。
3. 在可行路径对上缩短输入，用真实 JVM 回放。生成 JSON、离线 HTML 和 JUnit 5 测试。
4. 用 30 至 50 组有标签的原创样例，对照固定种子的随机测试，检查误报、耗时、输入规模和运行次数。回归测试覆盖不可判定情形。
5. 打磨 README、中文报告、架构说明和示例。用干净构建、Docker、实际生成的 JUnit 验收。
6. 审查公开内容，发布独立 GitHub 仓库，核对远端提交和匿名可读性。

## 新颖性与可行性

[ARDiff](https://github.com/resess/ARDiff) 研究如何扩展符号等价检查。[PASDA](https://arxiv.org/abs/2311.08071) 讨论如何处理无法确定的分区。[EvoSuiteR](https://www.evosuite.org/evosuiter/) 生成差异测试。已有工作包含相似思路，本项目以工程组合为贡献。重点展示返回值一致但输入数组被改写的情况，并把求得的同一个反例贯穿到双侧源码、数组单元差异、实测结果和可执行测试。可行性由构建、实测与复现实验检验。

## 八阶段升级记录

| 阶段 | 验收入口 |
| --- | --- |
| 1. 输出保护、JUnit 命名与未决状态 | [文件测试](src/test/java/diff/OutputTest.java) |
| 2. 每种别名关系独立保留反例 | [三数组报告](docs/trio/report.png) |
| 3. 穷举和消融 | [实验代码](src/test/java/diff/Study.java) |
| 4. 多种子和边界偏置基线 | [配对数据](benchmarks/study/seeds.csv) |
| 5. 真实修复 | [上游回放](benchmarks/history/README.md) |
| 6. 解释整数触发条件 | [条件验证](src/test/java/diff/DiagnosticsTest.java) |
| 7. 报告、说明与离线 HTML | [项目报告](REPORT.md) |
| 8. 干净构建、Docker 和公开发布 | [复跑说明](README.md) |
