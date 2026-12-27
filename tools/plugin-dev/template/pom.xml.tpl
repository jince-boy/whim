<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>dev.whim</groupId>
        <artifactId>whim-local-plugins</artifactId>
        <version>__PARENT_VERSION__</version>
    </parent>
    <groupId>dev.whim.plugins</groupId>
    <artifactId>__ARTIFACT__</artifactId>
    <version>1.0.0</version>
    <profiles>
        <profile>
            <id>plugin-archive</id>
            <activation>
                <property><name>whim.plugin.archive</name></property>
            </activation>
            <build>
                <plugins>
                    <plugin>
                        <groupId>org.apache.maven.plugins</groupId>
                        <artifactId>maven-assembly-plugin</artifactId>
                    </plugin>
                </plugins>
            </build>
        </profile>
    </profiles>
</project>
