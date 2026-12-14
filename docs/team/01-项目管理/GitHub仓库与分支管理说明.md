> **历史记录**。保留原阶段说明、数据和结论。 当前入口见 [SMDS 文档导航](../../README.md)。

> 团队脱敏副本：来自本地原始文档 `docs/01-项目管理/GitHub仓库与分支管理说明.md`。原始文件保持不变；个人路径、账户授权细节已移除，原始执行记录链接改为脱敏摘要。本副本不是原始证据，历史阶段陈述保留；当前状态以根 README 和最新报告为准。

# GitHub 仓库与分支管理说明
日期：2026-12-03。第二阶段阶段1检查，尚未同步远程。

## 仓库与分支
本地：<本机私有路径（未收录）>。
远程：https://github.com/3242857112-star/SMDS.git。
本阶段附件中的 rain 与此前用户明确统一为 SMDS 的指令不一致；保持现有地址，不擅自更换。
main 当前 889a6b3，跟踪 origin/main；本地 develop 从 889a6b3 创建。不创建个人分支。

## 历史与同步方案
远程跟踪基线 af9ad60（Initial commit），本地 889a6b3（初始化公共工程）为其后代，祖先检查通过。初始工作区干净。本阶段新增本文档。
拟推送 main 的工程提交为 889a6b3；develop 指向同一初始工程版本。当前已知历史无需合并，不覆盖远程历史。
真正推送前必须再次 fetch 并检查远程是否新增提交；如果远程变化则重新评估，不能强推。
用户确认后，使用普通 push 同步 main 和 develop；不得执行 push --force。

## 安全检查
.gitignore 排除 target、node_modules、dist、IDE个人配置、日志、.env、application-local.yml、临时和系统缓存；保留 .env.example 和锁文件。
跟踪文件名检查未发现真实 .env、本地配置或编译依赖目录。对已知两次提交的源码检查未发现 GitHub Token、私钥或非占位数据库密码；前端 password 空字符串为输入框初值，不是凭据。此检查不能证明不存在所有类型秘密。
未修改全局 Git 配置、仓库权限或成员账号。

## 协作者
无法从本地 Git 证明邀请是否接受或是否有写权限。需仓库拥有者在 GitHub Settings → Collaborators / Manage access 确认；不登录他人账号。

## 待确认
附件要求展示提交与目标并等待批准后 push。因此远程 push 未执行。
远程实时查询结果须在后续完成后补充，已有 origin/main 仅代表此前 fetch 结果。

实际远程查询：git ls-remote --heads origin 失败，错误 Recv failure: Connection was reset。不能据此确认远程当前未发生变化，推送前须重试 fetch。

## 同步结果更新
用户明确授权后已成功普通原子推送 main 和 develop 至 889a6b3，原 af9ad60 历史保留。详见同目录《GitHub仓库同步报告.md》。网页端可视验证受限，未标为通过。
