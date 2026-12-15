# 从 Java 文件到可执行反例

[返回首页](../README.md) · [完整报告](../REPORT.md)

```mermaid
flowchart TD
  A[旧版 Java] --> C[独立编译和读取 Tai-e IR]
  B[新版 Java] --> C
  C --> S[按数组引用关系划分输入]
  S --> I[创建一套共享输入符号]
  I --> L[旧版执行树和符号堆]
  I --> R[新版执行树和符号堆]
  L --> D[配对终止路径并构造观察差异]
  R --> D
  D --> Q{Z3 求解}
  Q -->|SAT| M[按数组总长度和数值绝对值之和缩小反例]
  Q -->|UNSAT| N[记录本分区未检出差异]
  Q -->|UNKNOWN| U[保留未决原因]
  M --> V[独立复制参数并在 JVM 回放两次]
  V --> H[校验结果并生成 HTML、JSON 和 JUnit]
  N --> F[汇总所有分区和截断记录]
  U --> F
  H --> F
```

## 阅读源码的顺序

| 文件 | 要看什么 |
| --- | --- |
| [Main](../src/main/java/diff/Main.java) | CLI 参数、输出路径和退出码 |
| [Program](../src/main/java/diff/Program.java) | 分开编译，读取两个版本的 IR，避免同名类冲突 |
| [Inputs](../src/main/java/diff/Inputs.java) | 用参数下标表示数组身份，枚举引用关系并定义初始域 |
| [Explorer](../src/main/java/diff/Explorer.java) | 调用栈、分支快照、堆写入和异常路径 |
| [Limits](../src/main/java/diff/Limits.java) 与 [Query](../src/main/java/diff/Query.java) | 预算、SMT 假设检查与超时记录 |
| [Comparison](../src/main/java/diff/Comparison.java) | 路径对、观察量、反例缩小、分区判定 |
| [Aliases](../src/main/java/diff/Aliases.java) | 用有限分区真值表化简引用关系，保留未知分区 |
| [Trigger](../src/main/java/diff/Trigger.java) | 双向验证纯整数的差异区间 |
| [Outputs](../src/main/java/diff/Outputs.java) | 检查目标冲突、临时文件写入与覆盖保护 |
| [Study](../src/test/java/diff/Study.java) 与 [Exhaustive](../src/test/java/diff/Exhaustive.java) | 运行多种子、消融和独立穷举实验 |
| [Replay](../src/main/java/diff/Replay.java) | 重建共享引用，比较真实返回值、异常和调用后数组 |
| [Regression](../src/main/java/diff/Regression.java) 与 [Report](../src/main/java/diff/Report.java) | 从同一份回放记录生成测试和报告 |
| [Benchmark](../src/main/java/diff/Benchmark.java) | 批量分析与固定种子随机对照 |
| [ComparisonTest](../src/test/java/diff/ComparisonTest.java) | 将测试源码分别编译到两个独立类加载器，检查通过与断言失败 |

## 一个关键不变量

同一个参数数组在一条路径的所有调用帧中指向同一个对象。路径分叉时复制堆映射，映射中的数组状态和 Z3 公式不可变。执行写操作时只替换本路径的绑定。由此同时满足三点。

1. 函数中对数组的原地写入可以被调用者看到。
2. 局部参数重新指向新数组不会改变调用者持有的引用。
3. 一条路径或一个版本的写入不会污染其他路径、另一个版本或入口参数。

## 示例 JSON

`analysis.partitions` 的每条记录表示一种输入引用关系。位置为 `-1` 表示整数，非负数表示该数组首次出现的参数编号。例如 `[0, -1, 0]` 表示第 1 和第 3 个参数是同一个数组。JSON 中相同内容的两个列表本身不能表示对象身份，重放时要使用 `owners`。

`analysis.witness.before.lines` 和 `after.lines` 来自 IR 的行号映射，省略连续重复项，路径条件只包含分支和正常或异常执行条件，初始输入域另见 `analysis.limits`。行号用于解释，字节码可能把多个返回点映射到同一源码行。

每个分区的 `evidence` 按 RETURN、EXCEPTION、MUTATION 存储具体反例。键表示求解的观察量，内部 `kind` 表示该输入的首要差异类别，例如一个写入反例也可能先改变返回值。`warnings` 只记录本分区的不完整性。`aliasRules` 汇总各类别存在反例的分区，`triggers` 给出纯整数输入的条件和覆盖状态。两种规则的量词见[报告第 5.6 节](../REPORT.md)。

`minimality` 的值为 PROVEN_WITHIN_BOUNDS、UNCONFIRMED 或 NOT_APPLICABLE。`sharingRequired` 仅在发现差异且独立分区完整检查无差异时为真。单次查询超时限制作用于 Z3，无法限制 JVM 回放时间。
