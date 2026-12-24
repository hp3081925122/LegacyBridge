# LegacyBridge

在 Minecraft 1.21.1 NeoForge 中运行本机已有的 1.20.1 Forge 模组。工程处于开发验证阶段，主要测试环境为 Java 21、NeoForge 21.1.267。目标是覆盖多种模组共用的旧接口，每个模组的可用程度仍需按实际版本和依赖验证。

## 安装

1. 使用独立的 1.21.1 NeoForge 游戏实例和新测试世界。已存在的存档先备份，升级后的物品数据、方块实体和世界生成结果可能无法原样回退。
2. 在同一个 `mods/` 根目录放入 `legacybridge-1.21.1-neoforge-0.1.0-dev.jar` 和要运行的旧版原包，保留原文件。只安装来源可信的模组。兼容层会在本机转换并执行旧模组的代码。
3. 按物理端安装所需依赖。对于有专门接口适配的 JEI、Curios、GeckoLib、Jade、Architectury API 和 Cloth Config API，请按需安装对应的 1.21.1 NeoForge 版本。已核对的版本包括 Architectury 13.0.12 和 Cloth Config 15.0.140。避免同一 Mod ID 同时存在两个版本。
   旧版原版进度触发器支持通过静态字段在公共初始化阶段无条件注册的常见写法。转换时只把已识别的注册移至 NeoForge 注册事件，保留原版玩家条件检查。已接入旧版通配条件、数值范围、物品、位置、实体和 NBT 条件读写，转换物品标签、耐久、损耗、附魔、药水和自定义数据。自定义 Forge 物品条件类型、继承旧版 ItemPredicate 的扩展，以及其他已拆分成独立组件的旧物品 NBT 仍需单独适配。条件分支中注册、运行时动态创建等写法仍需单独核对。新版已移除的 Realms 32 位警告仅保留独立的界面类型标识。

   使用 Bookshelf 20.x 的旧模组请安装一份 NeoForge 1.21.1 版 Bookshelf（已核对 21.1.81），不要同时放入旧版前置。已接入平台查询、物品提示、资源重载以及常用 JSON、NBT 和网络序列化接口。Enchantment Descriptions 17.1.21 和 Botany Pots 已通过离线链接检查。花盆的 143 份原版材料配方通过了反序列化和网络往返检查，实际种植、自动导出和客户端渲染仍待进游戏验证。Tips 的界面索引已通过离线检查。GameStages 的进度触发器已通过注册及读写验证，物品拾取还需要通用事件适配。

   使用 Puzzles Lib 的旧模组请安装 1.21.1 NeoForge 版 Puzzles Lib（已核对 21.1.66），无需另装 8.x。已适配常用注册、生命周期、客户端事件、实体组件及网络消息。旧版数据生成器和依赖旧附魔子类的注册仍不支持。
   使用 Balm 的旧模组请安装一份 1.21.1 NeoForge 版 Balm（已核对 21.0.67、21.0.68）。支持旧版初始化、消息与配置同步、容器存档和动态模型的接口转换。新版 Balm 自带 Kuma API。不要再放入 7.x 的 Forge 前置。
   使用 Kotlin 语言入口或依赖 Kotlin for Forge 的旧模组请安装 1.21.1 版 Kotlin for Forge（核对版本 5.12.0），无需同时安装 4.x。当前适配涵盖语言入口、对象事件订阅、配置及注册委托。旧能力扩展和泛型事件监听尚未适配。
4. 对于添加方块、物品、实体、菜单、配方或联网协议的模组，服务端和客户端使用相同的桥接层、旧包和依赖。仅客户端的模组按其原说明安装。
5. 进入游戏后检查 `.legacybridge/latest.txt` 和 `logs/latest.log`。先在新世界核对注册内容、实际操作、保存重进和联机，再考虑使用存档副本。

示例目录使用建筑之杖作为单个测试目标。

```text
实例目录/
├─ mods/
│  ├─ legacybridge-1.21.1-neoforge-0.1.0-dev.jar
│  └─ constructionwand-1.20.1-2.11.jar
├─ config/
│  └─ legacybridge.properties
└─ .legacybridge/
   └─ latest.txt
```

## 限定测试范围

配置文件为可选项。默认扫描 `mods/` 直属目录的候选 JAR。可在 `config/legacybridge.properties` 写入以下内容，仅让桥接层接管指定原包。多个 ID 用英文逗号分隔。未纳入范围的文件仍由 NeoForge 的常规发现规则处理。一个 JAR 内多个 ID 作为整体处理，排除项优先。

```properties
include=constructionwand
exclude=
```

临时覆盖可用 JVM 参数 `-Dlegacybridge.include=constructionwand` 或 `-Dlegacybridge.exclude=modid`。排查时应一并纳入依赖的旧包。

## 查看兼容结果

| 记录 | 含义 |
|---|---|
| `ACCEPT` | 已将转换视图提交给加载器。还需核对依赖、注册、进入世界和具体玩法。 |
| `REJECT` | 存在已知阻塞。其后列出类型、方法、字段、资源或注入点及来源。 |
| `EXCLUDED` | 配置未选择此文件。 |
| `DATAGEN` | 发现仅离线数据生成路径使用的差异。可设 `-Dlegacybridge.strictDatagen=true` 将这些差异一并检查。 |
| `HOOKS` | 根据本次使用的旧接口启用的运行期支持。 |
| `ERROR` | 转换或提交失败。完整异常见游戏日志。 |

自定义启动服务、跨版本失效的 Mixin 注入点、复杂渲染管线、数据驱动注册和变更过的第三方 API 仍可能阻止加载。发现不支持的代码时会显示具体问题。遇到问题应保留原包文件名、目标加载器版本、发现报告和第一段异常。

## 开发与检查

Gradle 工程位于仓库根目录。构建符号索引需要本机 ForgeGradle 缓存中的 1.20.1 SRG 到官方映射表及 Forge 47.4.23 官方映射开发包，可用 `-PlegacyNames=路径` 和 `-PlegacyApi=路径` 指定。使用 JDK 21，在工程目录执行以下命令。

```powershell
.\gradlew.bat bridgeJar -Pminimal
.\gradlew.bat bridgeAudit -Pminimal "-Psamples=D:\整合包\mods"
```

完整发现服务包位于 `build/libs/`。离线检查也支持单个 JAR 或 UTF-8 路径清单，结果在 `build/bridge/audit/` 下的 `mods.tsv` 和 `issues.tsv`。通过静态检查表示当前规则未发现阻塞。样本通过率、双端启动、功能对照和渲染对照分别统计。

## 实现分工

- 通用转换处理游戏与 Forge 的符号、类型、方法签名、事件总线、资源和注册时序。
- 共用运行库处理旧版物品标签、配方输入、网络通信、能力、实体、工具装备、界面与渲染语义。
- 公共前置有单独的接口适配，保留依赖检查。新增模组遇到的问题优先提炼成可复用的旧接口规则。
- 原包留在原处。转换结果与原包组成运行期视图，未改动的素材直接从原始 JAR 读取。桥接层发行物不打包这些原模组。