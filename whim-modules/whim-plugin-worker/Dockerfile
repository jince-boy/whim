ARG JAVA_IMAGE=eclipse-temurin:25-jre-noble
FROM ${JAVA_IMAGE}
LABEL com.whim.plugin.worker.api="3"
WORKDIR /worker
COPY target/whim-plugin-worker-*.jar /worker/worker.jar
USER 10001:10001
ENTRYPOINT ["timeout","-k","1","20","java","-Xmx192m","-XX:ActiveProcessorCount=2","-jar","/worker/worker.jar"]
