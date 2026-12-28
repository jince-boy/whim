---
layout: home
pageClass: whim-home
title: Whim · 模块化后台开发框架
titleTemplate: false
description: 基于 Java 25 和 Spring Boot 4.1，支持按操作划分数据权限。业务模块可随主应用发布，也可作为插件独立交付、在线升级。
hero:
  name: Whim
  text: 模块化后台开发框架
features:
  - title: 身份认证与安全审计
    icon: security
    details: 支持行为验证码和两步验证。系统能识别同一账号跨 IP 登录失败、同一 IP 尝试多个账号等异常行为，按策略限制访问并记录安全事件。
  - title: 组织管理与权限控制
    icon: permissions
    details: 部门和岗位描述任职关系，角色决定操作权限和数据范围。一个账号拥有多个角色时，只有授予当前操作的角色才参与数据范围计算。
  - title: 模块化开发与自动配置
    icon: modules
    details: 业务代码按领域划分为独立的 Maven 模块。认证、持久化和缓存等公共组件通过 Spring Boot 自动配置按需装配。
  - title: 插件扩展与在线升级
    icon: release
    details: 每个插件版本都有独立的类加载器和 Spring 上下文。新版本就绪且切换事务提交后才接管请求，升级无需重启主应用。
  - title: 任务调度与运行监控
    icon: monitor
    details: 接入 SnailJob 后可跨节点调度任务。Whim 持续监控接口耗时和慢 SQL，插件连续故障达到阈值时自动熔断。
  - title: 文件存储与流式处理
    icon: data
    details: 文件支持本地和对象存储，大文件断点续传时只需补传缺失的分片。Excel 支持逐行校验、分批导入和流式导出。
---
