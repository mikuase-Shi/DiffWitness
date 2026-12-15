# Build and provenance

The implementation uses a separately resolved Tai-e release. No course handout, grader, submitted lab sources, or lab test suite is needed to build or run this repository.

| Component | Version | Use |
| --- | --- | --- |
| [Gradle](https://github.com/gradle/gradle) | 9.7.1 | Generated wrapper, launchers, build and test tasks. The distribution SHA-256 is pinned in [wrapper properties](../gradle/wrapper/gradle-wrapper.properties). |
| [Tai-e](https://github.com/pascal-lab/Tai-e/releases/tag/v0.5.4) | 0.5.4 | Java class loading and three-address IR |
| [Z3](https://github.com/Z3Prover/z3) | 4.15.4 | Direct com.microsoft.z3 API and native libraries from [SoSy-Lab's Maven package](https://repo.maven.apache.org/maven2/org/sosy-lab/javasmt-solver-z3/4.15.4/) |
| [Jackson](https://github.com/FasterXML/jackson-databind) | 2.19.0 | JSON result serialization |
| [JUnit Jupiter](https://github.com/junit-team/junit5) | 5.12.2 | Tests and generated baseline assertions |

See [build.gradle](../build.gradle) for coordinates. Run `./gradlew dependencies` for the resolved transitive dependencies. The Docker build uses the Temurin 17 JDK because comparisons compile the two inputs at runtime. Compiled dependencies and container images are not checked in.
