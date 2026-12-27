-- 可选演示种子，仅限首次空库。由 Store 在单事务里运行，姓名及操作均为虚构。
INSERT INTO work(title,owner) VALUES('校验预约日期','演示乙');
SET @demo_id=LAST_INSERT_ID();
INSERT INTO plan(work_id,due,priority) VALUES(@demo_id,'2026-12-15','普通');
INSERT INTO criterion(work_id,label) VALUES(@demo_id,'早于当天的预约应被拒绝');
INSERT INTO scenario(work_id,steps,expected) VALUES(@demo_id,'选择昨天','提示重新选择日期');
INSERT INTO history(work_id,actor,action,note) VALUES(@demo_id,'示例','导入种子','预约日期，含计划、清单及用例');
