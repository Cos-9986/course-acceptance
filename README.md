# 课程项目任务与验收管理系统

这是供协作的起始源码快照。保留教学项目的业务实现和自动化测试，包含 Codex 工具辅助的内容。初始导入不代表任何成员独立开发了整套系统。只用于可信本机演示，全部样例均为虚构。没有个人授权工具、云端凭据、模型调用记录或原私有仓库历史。云端授权在此版本固定关闭。

## 在 Windows x64 上运行

1. 需要 Python 3.10+、JDK 21 与 MySQL 8.4 解压版。不要对接正在使用的数据库。JAVA_HOME 和 MYSQL_HOME 分别设置到含 bin 的根目录，建议与项目放在同一盘。缺少路径时启动器会临时询问。可在当前命令窗口用 COURSE_PYTHON 指定 Python。
2. 四个 Java 依赖不入库。在同一电脑已有获准的 lib 文件夹时，用 Python 运行 prepare_lib.py，并将该文件夹路径作为第一个参数。也可以在项目根目录新建 lib，按下列坐标取得对应发行版后放入，再运行 python prepare_lib.py 核对 SHA-256。此脚本仅访问本地文件，不下载、不覆盖。
3. 在全新目录双击 demo.cmd，首次空库会读 seed.sql。若不需要样例，用另一份全新目录双击 start.cmd。访问 http://127.0.0.1:18635/，使用启动窗口的临时角色口令。A 登记、编写用例、送审，B 复测、核对和评审。退出网页后在自己的窗口按回车停服。只要目录已导入任务，以后就不会再次装入种子。验证种子改动请重新克隆至空目录，保留旧库。
4. 配置上述环境后，python run.py --probe 只跑本机模拟和参数检查。接口回归另需 Node.js 24，双击 selftest.cmd 在临时库运行。test/api.mjs 验证权限、状态、并发与重启。test/browser.mjs 和 test/mobile.mjs 是可选的自动化测试，完整模式另需本机 Chrome、playwright-core 和已配置的离线模型，四项协作任务无需启动模型。

## 依赖坐标与校验

- com.google.code.gson:gson:2.12.1
- com.mysql:mysql-connector-j:9.2.0
- org.apache.tomcat:tomcat-annotations-api:10.1.61
- org.apache.tomcat.embed:tomcat-embed-core:10.1.61

精确文件名与 SHA-256 见 prepare_lib.py。使用有权使用的依赖。前端使用随附的 Vue 3.5.44 浏览器生产版，许可见 web/vue-LICENSE.txt。没有附带模型、JDK、MySQL 服务端或其他二进制包。

## 入库范围

只提交本人检查过的源文件。不要上传 .run、lib、密钥、口令、日志、个人资料、学校原件、报告、视频、截图和旧 Git 历史。默认仅本地数据，模型建议不改变验收结果。
