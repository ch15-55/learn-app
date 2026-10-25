# 页面迁移

本轮为2.0.27/code70未发布候选；2.0.26正式包、发行清单保留。静态入口逐项见entry-inventory.md；测试、同包身份与边界以handoff最终段为准。

| 原内容 | 现在的位置 |
|---|---|
| 今日的进度、容量、续学、日结、备份、工具与管控 | 今日→更多今日信息；任务和小测仍在今日直接进入 |
| 计划的知识树、路线、课表、全程、窗口、挡期、学期和重排 | 计划→计划管理；计划默认保留近14天任务 |
| 复盘四个标签页 | 学习报告、错题与复习、每日复盘、考试记录四个页面 |
| 错题与复习的长混合列表 | 错题本、随机复习、知识队列、生词本、纸书回访、易混对照六个页面 |
| 我的设置与备份表单 | 学习与规划、工具与助手、显示与提醒、数据与备份、其他五组入口 |
| 学习工具六个标签 | 搜索、概念卡、书架、里程碑、今日用书、本地工具六个入口 |
| 本地工具面板 | 公式、计算器、进制、单位、高数直观图、C++追踪、计组计网过程图七个页面；保留提示词漏列的原有工具 |
| 任务内笔记、照片/代码、书签 | task/{id}/notes、photos、bookmarks；完成确认和任务编辑另页 |
| 知识点详情与纠正、知识内容编辑 | plan/node/{id}、plan/node-edit；保留原纠正、复习、前置校验与保存调用 |
| 课表长表单、导入校正 | plan/windows、course、personal、import、course-fix、block、exam-week、academic、semester |
| 错题收录、连续拍、规则、篮子、打印、知识点选择、保存筛选 | wrong/capture、capture-queue、rules、basket、print、nodes、save-filter |
| 错题原题/作答/订正、材料、提问卡、掌握依据、重做、对照、争议、拆分 | 相应wrong/*或node/evidence实体页面；旧答案仍须主动展开 |
| 概念卡编辑/详情、目录索引、里程碑依据、本地资料搜索 | hub/card-edit、card、book-toc、milestone、material-search |
| 历史复盘、考试编辑、整卷开始、日结、今日重排预览、附件预览 | review/reflection、exam、paper-start；today/day-done、replan；evidence/view |

导航由NavHost保存页面和实体ID；复杂参数只传小型草稿/元数据，图片字节仍放原存储。选择器通过SavedStateHandle返回值，不保留捕获旧页面的全局回调。返回按钮和系统返回统一处理搜索/筛选状态；底栏仅在今日、计划、复盘、我的显示。

小型删除、撤销、联网范围确认保留对话框。没有新增导航、网络、计时、备份权限；没有修改DAO、schema、学习资料JSON、题目身份或复习间隔。
