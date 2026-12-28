# unidbg-fetch-qsign

获取QQSign通过Unidbg

GitHub 与 Gitee 内容同步, 下面用的是 Gitee 地址

有需求换 GitHub 也行

## 安装java

- 下载并安装适用于自己系统的jdk或jre https://bell-sw.com/pages/downloads/
- Termux: `pkg install openjdk-17` (或 apt 同理)

## 1.4.0 版使用流程

- 获取qsign(克隆)

```bash
git clone --depth=1 -b 1.4.0 https://gitee.com/KudouShinnyan/qsign.git
```

或直接下载zip然后解压: [Gitee](https://gitee.com/KudouShinnyan/qsign/repository/archive/1.4.0.zip) 或 [GitHub](https://github.com/KudouShinnyan/qsign/archive/refs/heads/1.4.0.zip)

用终端或CMD进去qsign目录

- 克隆txlib分支

```bash
git clone --depth=1 -b txlib https://gitee.com/KudouShinnyan/qsign.git ./txlib
```

- 启动qsign(不再需要android id)

```bash
bash bin/unidbg-fetch-qsign --basePath=txlib/某某QQ版本
```

(CMD就不要用bash了, 路径改用反斜杠; Termux脚本会探测包管理器装的jdk, 真机未实测)

"某某QQ版本"换成txlib目录里有的版本号

- Linux创建防闪退脚本(可选)

```bash
printf '%s\n' '#!/bin/bash' '' 'while true; do' '    bash bin/unidbg-fetch-qsign --basePath=txlib/某某QQ版本' '    sleep 1' 'done' > qsign.sh && chmod +x qsign.sh
```

后续用 `./qsign.sh` 启动就行

- 修改文件

gocq的话是用1.2.0版的gocq, 要修改的文件是gocq运行目录的config.yml文件

假如文件是由旧版生成的那就删了重新生成, 编辑文件把没注释掉的sign-server项下边url单引号里的横杠改成 http://127.0.0.1:8081

在[protocol](https://gitee.com/KudouShinnyan/qsign/tree/protocol/)分支找到需要的版本, 复制 "原始数据" 的链接并下载, 放进gocq运行目录的data/versions

安卓爪机改名为1.json, 安卓平板改名为6.json, 完成后启动gocq就是了

Yunzai 3.0或Miao-Yunzai的话是在Yunzai目录的config/config/bot.yaml文件

在最后面插入一行:

```yaml
sign_api_addr: http://127.0.0.1:8081/sign?key=114514
```

已有这一行的话就直接修改, icqq用最新版

完成之后启动Yunzai就是了

## 配置

`qsign.json` 可选, 查找顺序: 版本目录 → `txlib` 根 → 内置默认。`txlib` 分支里已经带了一份, 克隆下来即可; 版本目录里的同名文件优先, 换配置时记得一并处理, 否则旧文件会把新画像盖掉。9.x 默认把 EnvData 与 `HAS_SUBMIT` 状态写到 `basePath/sessions.json`, 用于 qsign 单独重启后不用手动补 `/submit`; 不写 token、密钥或签名结果。LEGACY 档不启用。

常用开关:

| 项 | 默认 | 说明 |
|---|---|---|
| `trace_reads` | `false` | 打开后 `/diagnose` 多出 `prop:` / `jni:` / `file:` 读取计数, 用完记得关回去 |
| `persist_sessions` | `true` | 9.x 保存 EnvData 与 `HAS_SUBMIT`, qsign 重启后免手动补 `/submit`; 设 `false` 关闭 |
| `session_store` | `sessions.json` | 会话状态文件路径, 相对 `basePath`, 也可写绝对路径 |
| `normalize9x` | `true` | 9.x 下修正自相矛盾的环境值, 设 `false` 可完全按配置文件原样对照 |
| `strictMethod` | `false` | 打开后未补环境的 `FEKit` / `ChannelProxy` / `Dtc` 方法不再返回空值, 改为抛原始报错, 便于定位 |
| `virtualRoot` | 空 | 非空时优先读该目录下的真实文件, 未命中再走内存模拟 |
| `high_version_adapt` | — | 高版本后端策略、CPU 画像、诊断开关 |

启动时另有 `/diagnose` 可查当前档位、异常记录、hook 命中:

```bash
curl http://127.0.0.1:8081/diagnose
```

## 版本分档

启动时读 `libfekit.so` 的 `.dynsym` 自动分档, 不用手改配置:

| 档位 | 覆盖范围 | 行为 |
|---|---|---|
| LEGACY | 8.9.x ~ 9.1.x | 原生 so, 不挂额外 hook, 旧取值逐字不变 |
| HIGH | 9.2.35 ~ 9.3.35 | 补 `/proc`、`/sys` 频率、uname / getcpu / getrusage 等环境 |
| QVMP | 9.3.65 起 | 在 HIGH 基础上锁 `unicorn=true`、`dynarmic=false`、`count=1` |

**已实机验证**: 8.9.63(LEGACY)、9.2.35 / 9.3.35(HIGH)、9.3.85(QVMP), 以及 Android Pad `6.json` + 9.3.85 组合; 含登录、收消息、真实发消息、40 分钟 token 刷新, 宿主覆盖 Windows 原生 Java 17 与 WSL Java 25。

9.0.x / 9.1.x 未单独实测, 无 HIGH 动态符号时按 LEGACY 处理。上表列出的版本均算出过 `code:0` 的签名, 9.3.85 另完成过完整登录链; 分档决定的是补哪套环境与后端策略。

## 验证记录

以下为 1.4.0 开发期在本分支上跑过的验证, 供改动代码时对照; `master` 分支的 README 只讲怎么用, 不放这些。

- 四档 `8.9.63` / `9.2.35` / `9.3.35` / `9.3.85`: `/` → `/diagnose` → `/register` / `/submit` / `/request_token` / `/sign` / `/energy` / `/custom_energy` 全 `code:0`, 异常计数 0, 无 `ERROR Main - API`, 退出均为 `qsign 已停止`。
- 实机(Windows 原生 Java 17 + `unicorn.dll`)完成登录、收消息、真实发消息与 40 分钟 token 刷新; Linux Java 11 离线编译 0 error。最终 jar 在该画像版包基础上经过多轮重构与重编译, 新增代码为 OS 无关的会话文件 I/O; 每次改动后 Linux 四档均重跑。
- 9.x 重启不必再补 `/submit`, LEGACY 不落盘; `trace_reads` 开时 `/diagnose` 出现 `prop:` / `sysprop:` / `jni:` / `file:` 四类计数, 关时全 0(本轮 9.3.85 实测 `45 / 5 / 43 / 105`, 读数随 so 版本与调用路径略有浮动); 故障注入下 `recreate` 成功、`WorkerBusyError` 文案稳定。
- 配置与内置默认里的 `http.agent` / `os.version` 已直接写真机值, `/diagnose` 不再逐次显示 `[已归一]`; `qimei36` 在 `/register`、自愈注册与签名三处统一小写, 大小写不同不会误判设备档案变更; 已移除无对应 JNI 实现的 `/get_byte` 路由。
- 强制下线、限制发言、冻结、扫脸属账号与会话侧风控, 补环境不保证解决, 也不拿它反推画像好坏。

## 自己编译

```bash
git clone --depth=1 -b source-1.4.0 https://gitee.com/KudouShinnyan/qsign.git
cd qsign
./gradlew shadowJar
```

需 JDK 11 及以上, 产物为 Java 11 字节码。`libs/` 下需放 `unidbg-android-1.0.7.jar` 和 `fastjson-1.2.83.jar`, 少一个都起不来(后者是启动期解析 `dtconfig.json` 的必需依赖)。
