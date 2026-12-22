<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                xmlns:p="http://maven.apache.org/POM/4.0.0" exclude-result-prefixes="p"
                xmlns="http://maven.apache.org/POM/4.0.0">
    <xsl:output method="xml" encoding="UTF-8" indent="yes"/>
    <xsl:template match="/">
        <project>
            <modelVersion>4.0.0</modelVersion>
            <parent>
                <groupId>com.whim</groupId>
                <artifactId>whim-framework</artifactId>
                <version>${revision}</version>
            </parent>
            <artifactId>whim-framework-runtime</artifactId>
            <packaging>pom</packaging>
            <description>由 whim-framework 的模块声明自动生成，请勿手工维护。</description>
            <dependencies>
                <xsl:for-each select="p:project/p:modules/p:module">
                    <xsl:sort select="."/>
                    <xsl:variable name="child" select="document(concat(normalize-space(.), '/pom.xml'))/p:project"/>
                    <xsl:if test="not($child/p:artifactId)">
                        <xsl:message terminate="yes">无法读取框架模块 <xsl:value-of select="."/></xsl:message>
                    </xsl:if>
                    <!-- 默认导出所有普通框架 JAR。聚合工程和显式标记为内部的模块不参与。 -->
                    <xsl:if test="(not($child/p:packaging) or $child/p:packaging='jar')
                                  and not($child/p:properties/p:whim.framework.export='false')">
                        <dependency>
                            <groupId><xsl:value-of select="($child/p:groupId | $child/p:parent/p:groupId)[last()]"/></groupId>
                            <artifactId><xsl:value-of select="$child/p:artifactId"/></artifactId>
                            <version><xsl:value-of select="($child/p:version | $child/p:parent/p:version)[last()]"/></version>
                        </dependency>
                    </xsl:if>
                </xsl:for-each>
            </dependencies>
        </project>
    </xsl:template>
</xsl:stylesheet>
