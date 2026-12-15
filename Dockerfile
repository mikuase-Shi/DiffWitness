FROM eclipse-temurin:17-jdk-noble
WORKDIR /opt/diffwitness
COPY build/stage/ build/
COPY diffwitness ./
COPY examples/ examples/
COPY benchmarks/ benchmarks/
RUN chmod +x diffwitness && mkdir -p out && chown 10001:10001 out
USER 10001:10001
ENTRYPOINT ["./diffwitness"]
CMD ["--help"]
