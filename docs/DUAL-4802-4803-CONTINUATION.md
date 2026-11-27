# Toki 双版本适配及新增功能交接

## 用户目标与约束
保留用户上传Toki_1.0.14.apk的功能行为，正常功能勿动。已完成48.0.2五项修复并用户验收全部正常，已正式替换H811566880/tok main并发布v1.0.15。新任务是同时支持48.0.2和48.0.3并加入下述功能。所有测试、编译、签名通过GitHub Actions，不在本地跑Gradle/Java；Python只读DEX分析可用。新任务尚未验收，不替换main或发布正式Release。开发期间不得给好友发送测试消息。

## 当前基线与工作树
正式main提交037504b18788a949fcc435a710240009319a6667，Release https://github.com/H811566880/tok/releases/tag/v1.0.15 。455单测通过含真实48.0.2 DM DEX契约。证书a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc。
原恢复工程 /var/minis/workspace/toki-original-recovery/project，分支recovery/original-apk-4802，有未跟踪tools请保护。
新独立工程 /var/minis/workspace/toki-dual-4803/project，分支adaptation/4802-4803，最新已核对HEAD037504b，干净。新功能尚未实现，新双版本CI尚未运行。多个子agent在开始时503/连接失败，不代表有后台工作。最后job7b186da9完全无工具执行；不要等待其结果。

## 附件与证据
/var/minis/attachments/uploads/TikTok_-_Videos__Shop___LIVE_48.0.2_APKPure.apk
/var/minis/attachments/uploads/TikTok_-_Videos__Shop___LIVE_48.0.3_APKPure.apk
/var/minis/attachments/uploads/Toki_1.0.14.apk
新版manifest确认com.zhiliaoapp.musically 48.0.3 code2024800030，59DEX全部与48.0.2字节不同（不意味着每个功能都失败）。
只读结构检查 /var/minis/workspace/tiktok-4803-compatibility.json、check_4803_shapes.py、tiktok-4803-dex-comparison.json。
新日志 /var/minis/attachments/uploads/LSPosed_20261127_210508.zip，已提取 /var/minis/workspace/toki-dual-4803/logs2105/log。
21:02宿主从48.0.2 identity b5704f5f97715fd4664f5b2a0969b6000657c2cdf6382439edb7a3fd15c2a68a变为cabf1d440b094024b33d7429ab56a0879965cc96b7c3fe23f299b93fa1c68dc9。重扫后评论/字幕/私信/自动滚动注册失败（有安全异常栈），布局/视频显示active=true。21:03回退48.0.2后原五项active=true。
48.0.3结构候选：评论X.07nx，字幕reverse候选X.07Ee尚须完整指纹；DM self X.0I92；CaptionKeva和IMTranslationService形状同48.0.2但指令须核实；TextTranslateAssem classes13新shape 0ff17b071d15740e623b2c1b9782f9665104c727f1db50a25c2e2b68b29d75bd，无现有规则匹配。

## 新功能已确认需求
1. 收件箱页面右下默认大号手指悬浮按钮（参考88214.png），可拖动、记忆位置，仅消息列表页显示。先模块设置选择一张收藏贴纸，点击直接发给明确识别为已有火花的好友，不再弹确认。每账号每天仅首次有效点击执行一次；一旦开始即持久记录当日已执行，后续点击不发送也不提示；重启/切账号回来不重置，部分失败也不再重发。未配置贴纸/无符合好友不消耗机会。不弹toast，用按钮正常/进行中进度/完成变灰带勾显示状态。手动触发不是定时群发。需验证火花字段、收藏贴纸接口和是否计入续火花，不把发送成功等同续火花成功。88214右侧各联系人挥手不是目标按钮，目标是右下大手指。
2. 聊天每条消息旁时间（88215.png），默认HH:mm可选秒，真实消息时间；已读双勾只用宿主真实状态，不伪造。
3. 信息流右侧点赞/评论/收藏/分享完整整数，不K/M/万，数字长自适应字号。
4. 信息流发布时间最终要求：保持官方原版时间位置，不新增文案下独立行；不显示年，MM-dd HH:mm:ss。炫彩字默认玫红到红的静态横向渐变和轻阴影；随原布局适应文案展开收起及字号，避免遮挡，不用当前时间冒充发布时间。独立开关。图88217参考。未要求发布地，不可把作者地区当发布地。
所有功能一起推进，但不要宣称已实现。目前仅需求已确认。

## 工具及重要教训
Python Androguard 4.1.4在/tmp/patblock-venv/bin/python，必要PYTHONPATH=/tmp/patblock-venv/lib/python3.12/site-packages。from loguru import logger;logger.disable('androguard')。
JVM在本机报可执行内存页错误，别反复尝试。GitHub私库gh凭据可用但不输出token。读github-sync-helper/android-dev相关SKILL，所有CI走workflow_dispatch独立分支。
生产匹配器HostDexIndex.java的shape/literals/linked必须GitHub dexlib2验证。之前Python literals对TextTranslateAssem算错，导致DM失败；真正48.0.2摘要e0c3d8ccd250a1d0b107f58134383a4b1af8ea29ab0083fa08505f51a3ceb7e6，发布rules摘要6216fd1d6ef39d8d9c83066d8b31d945bc9b41939c843350b65239380dcd6971。Dm4802DexContractTest.java和src/test/fixtures/tiktok-4802-dm-dex.zip（classes2,3,9,10,13）在私库中可作新版诊断范式，先生产计算再新增指纹。
原版评论必须3门控LIZJ()Z/LIZ(Z)Z/LIZIZ()Z，字幕blocked门控，不得改为TranslationService单条评论gate或Map返回值。DM四分支（toggle/auto/bind/self）已完整恢复，保留received_only和ThreadLocal finally恢复，不能setter写设置替代。
已修布局timer LJIIJ重命名LJIIIZ按完整Context,ViewGroup void唯一匹配，视频11/14参结果构造兼容。
旧profile各自不同code identity，保留各自旧成员正确，绝不能用新版zr去改其它宿主的qr/rq。新增规则保留旧匹配，Profile元数据迁移用标准javaproperties/UTF16长度checksum，不把元数据迁移称为旧宿主重扫验证。
下一步：先git status、读取21:02安全栈，建GitHub生产scanner诊断新版四项失效目标，并双版本真实DEX回归；其余新增功能分独立文件分工，避免并发编辑UI/schema冲突。若再次503不要循环委派无产出，应直接执行有限步骤或明确服务阻塞。
