# 1.4.0 定向验证

四份单元JUnit XML共44项，全部通过。

设备JUnit XML记录17项，其中16项通过，ScheduleDeviceTest首次失败原因为弹窗与底层页面同时存在两个滚动容器。限定弹窗的滚动容器后，使用tools/schedule_smoke.py重新安装并单独运行同一测试，结果为OK (1 test)，输出见schedule-smoke.txt。17项最终均已通过；保留首次失败记录便于核对。

本次验证包含旧预排迁移与学习记录保留、5分钟任务备份、跨日预算收缩、卡片直接打开5题测验、判分/恢复/自评、真实课表和本地计网讲解例题。截图位于../../screenshots/schedule-*.png。
