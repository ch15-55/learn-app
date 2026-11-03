# CE-F03：小屏大字号资料导入入口不可见

2026-11-04修改前登记，严重度S2：阻断本条件下全部文字导入，连带无法展开OCR/PDF入口；学习其他流程不受此证据影响。

候选C2d，生产SHA `7b907e6fb2f1b9a1f9ac6f0104cba49063e534ac2aecd2a660b130928cc26381`，测试SHA `dde0f3e91d97e7c33bb7ad795e32599e24f09381494548fc77f3b98d9fb304bb`。专用API33模拟器5870，360×640dp、font_scale=1.4、离线，合成档案C2d-JOURNEY-33。

步骤：我的→学习工具→资料内查找→查找文字资料行的“导入”。预期入口可见且可点击，展开资料名称/正文表单。实际标题占x40..680，导入按钮x680..680为0宽，截图没有按钮；真实点击前assertIsDisplayed失败。原始两次复现：`build/ce-fix-20261103/root/C2d/api33/ui-material-01/instrument.txt`、`ui-material-repro-02/instrument.txt`。第一套截图、语义、实际数据库快照在`api33/ui-pulls/full-ui-01/journey/material-C2d-api33-ui-material-01/`；第二套在`api33/ui-pulls/material-repro-02/`，不覆盖。

确认原因：MaterialSearchDialog.kt文字资料Row先测量无weight的长Text，剩余宽度为0；SpaceBetween没有为后面的TextButton预留宽度。最小修复给标题Text `Modifier.weight(1f)`，保留按钮固有宽度、标题允许换行。相邻OCR双按钮静态疑点未动态复现，单列风险，不顺手改。

事前验收：同小屏大字号、同离线合成档案，通过真实MainActivity展开导入，输入/保存/搜索/读取文字；导出真实SAF ZIP、预览恢复并逐对象读回；小屏键盘取消和导航保持学习记录。保持原UI断言和旧失败。生产输入变化另立C3，完整重建双包并在API33/API36分别执行已登记核心、正式30次备份和六词汇范围；此前C2d通过不得移名为C3。
