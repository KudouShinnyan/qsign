# unidbg-fetch-qsign

获取QQSign通过Unidbg

(好久没尝试登录了, 不知道还能不能用)

GitHub 与 Gitee 内容同步, 下面用的是 Gitee 地址

有需求换 GitHub 也行

## 安装java

- 下载并安装适用于自己系统的jdk或jre https://bell-sw.com/pages/downloads/

<details>
<summary>1.1.0版使用流程</summary>

- 获取qsign(克隆)

```bash
git clone --depth=1 -b 1.1.0 https://gitee.com/KudouShinnyan/qsign.git
```

或直接下载zip然后解压: [Gitee](https://gitee.com/KudouShinnyan/qsign/repository/archive/1.1.0.zip) 或 [GitHub](https://github.com/KudouShinnyan/qsign/archive/refs/heads/1.1.0.zip)

- 从device.json文件查看并复制android id

gocq直接在运行的目录就能找到文件

Yunzai 3.0是在Yunzai目录的data/device.json

Miao-Yunzai是在Yunzai目录的data/icqq/QQ号/device.json

把android id复制下来, 后面的 "某某id" 改成你复制的id

假如用多个只因器人也许要把android id改成一样的

- 启动qsign

用终端或CMD进去qsign目录

```bash
bash bin/unidbg-fetch-qsign --host=0.0.0.0 --port=8081 --count=1 --library=txlib/8.9.63 --android_id=某某id
```

(CMD就不要用bash了)

- 修改文件

gocq的话可以用1.1.0版的gocq, 要修改的文件是gocq运行目录的config.yml文件

假如文件是由旧版生成的那就删了重新生成, 编辑文件把没注释掉的sign-server右边单引号里的横杠改成 http://127.0.0.1:8081

改完之后启动gocq就是了

Yunzai 3.0或Miao-Yunzai的话是在Yunzai目录的config/config/bot.yaml文件

在最后面插入一行:

```yaml
sign_api_addr: http://127.0.0.1:8081/sign
```

已有这一行的话就直接修改, icqq用0.4.10版

完成之后启动Yunzai就是了

</details>

## 1.1.9 / 1.2.1 版使用流程

(两者流程差不多, 但貌似 1.2.1 不兼容 arm 的系统)

- 获取qsign(克隆)

```bash
git clone --depth=1 -b 1.1.9 https://gitee.com/KudouShinnyan/qsign.git
```

或直接下载zip然后解压: [Gitee](https://gitee.com/KudouShinnyan/qsign/repository/archive/1.1.9.zip) 或 [GitHub](https://github.com/KudouShinnyan/qsign/archive/refs/heads/1.1.9.zip)

(想用1.2.1的话把上面的 1.1.9 换成 1.2.1 就行)

用终端或CMD进去qsign目录

- 换掉自带的txlib

原作者打包时自带的txlib有点旧, 删掉txlib目录, 克隆本仓库的txlib分支:

```bash
git clone --depth=1 -b txlib https://gitee.com/KudouShinnyan/qsign.git ./txlib
```

- 启动qsign(不再需要android id)

```bash
bash bin/unidbg-fetch-qsign --basePath=txlib/某某QQ版本
```

(CMD就不要用bash了)

 "某某QQ版本" 换成txlib目录里有的版本号, 挑个想用的就行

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
