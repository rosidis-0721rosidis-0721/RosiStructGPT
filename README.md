# RosiStructGPT

**让玩家在探索世界时，遇见彼此亲手建造的房屋。**

**Let players discover each other’s builds as they explore the world.**

v1.5.0 · Minecraft Java Edition **1.21.11** · Java **21** · Paper / Folia · [MIT](LICENSE) · **Rosidis/罗西迪斯**

**主要制作人 / Main creators:** Rosidis/罗西迪斯 · ChatGPT（AI 协作开发 / AI-assisted development）

[项目初衷 / Motivation](#why) · [安装 / Installation](#install) · [导入住宅 / Import a house](#house) · [配置 / Configuration](#settings) · [多模块结构 / Modular structures](#modules) · [验证 / Verification](#verify) · [构建 / Build](#build)

<a id="why"></a>

## 项目初衷 / Motivation

项目最初的目标，是把一间由玩家在服务器里建造的小屋放进平原村庄。沿着村道走来，玩家能推门进去，打开箱子，认出朋友留下的设计。我们也希望保留原有地形，让新内容随着玩家探索新区块自然出现。

We started with a small house built by a player on our server. We wanted other players to find it along a village road, step inside, open a chest, and recognize a friend’s work. We also wanted to keep the existing terrain generator and let new builds appear as players explored new chunks.

RosiStructGPT 把建筑文件和生成逻辑分开。建筑师可以在游戏内搭建并导出模板，管理员通过文件配置生成规则和战利品。公开版以空目录启动，所有建筑均由服务器管理者提供。

RosiStructGPT separates builds from generation logic. Builders create and export templates in the game. Administrators configure placement and loot through files. The public edition starts with empty content directories. Server owners supply all structures.

## 工作原理 / How it works

1. **读取 / Read**  
   服务器启动时，插件读取 `plugins/rosidis/` 中的住宅模板、YAML 配置和外部结构包。  
   At startup, the plugin reads house templates, YAML settings, and external structure packs from `plugins/rosidis/`.
2. **注册 / Register**  
   插件生成 `generated.zip`，并在 Paper 的 `DATAPACK_DISCOVERY` 阶段注册有内容的数据包。插件会在每次启动时重新生成该文件，修改时请编辑源文件。  
   The plugin builds `generated.zip` and registers the pack during Paper’s `DATAPACK_DISCOVERY` event when it contains resources. Edit the source files, as the plugin rebuilds the ZIP on each startup.
3. **生成 / Generate**  
   Minecraft 使用原版 Jigsaw 拼图、模板池和结构集决定建筑的选取与位置。已生成的区块不会补建。  
   Minecraft uses vanilla jigsaw blocks, template pools, and structure sets to choose and place structures. Previously generated chunks are left intact.

住宅模式将模板加入原版平原村庄的住宅池，还可以让同一模板在普通平原独立生成。多模块模式读取管理员编写的原版世界生成文件。两种模式都可以在同一台服务器上使用。

House mode adds templates to the vanilla plains village house pool. The same template can also generate as a standalone building in plains biomes. Modular mode reads vanilla world generation files supplied by the administrator. Both modes can run together.

<a id="install"></a>

## 安装 / Installation

| 项目 / Component | 中文 | English |
| --- | --- | --- |
| Minecraft | 仅限 Java 版 1.21.11，数据包版本 94.1 | Java Edition 1.21.11 only, data pack version 94.1 |
| Java | 使用 Java 21 运行服务器 | Run the server on Java 21 |
| 服务端 / Server | 面向支持 Paper 数据包发现 API 的 Paper、Folia 及兼容分支。项目源于 Lophine，具体分支构建需自行验证 | Targets Paper, Folia, and forks that support Paper’s data pack discovery API. The project began on Lophine. Verify compatibility with your specific server build. |
| CraftEngine | 可选。自定义内容适配 26.9.2，并需要对应的内容包 | Optional. Custom content targets 26.9.2 and requires the corresponding content packs |

1. 备份世界并停服，将 `RosiStructGPT-1.5.0.jar` 放入 `plugins/`。同一时间只安装一个版本。  
   Back up the world, stop the server, and place `RosiStructGPT-1.5.0.jar` in `plugins/`. Keep only one version of the plugin in that directory.
2. 启动服务器，在控制台执行 `rosistructgpt`。全新安装应显示「就绪，暂无启用的结构」。  
   Start the server and run `rosistructgpt` in the console. A fresh installation should report “Ready. No structures are enabled.”
3. 停服后按下面的步骤添加内容。每次增删模板或修改配置后都要完整重启。插件会自动注册生成的数据包，手动复制到世界的 `datapacks/` 目录会造成重复。  
   Stop the server and add content as described below. Fully restart the server after adding, removing, or editing templates or settings. The plugin registers the generated pack automatically. Copying it into the world’s `datapacks/` directory would create a duplicate.

**旧版迁移 / Migrating from a bundled edition**

原先使用内置建筑的服务器应先备份 `plugins/rosidis/` 和世界。公开版只加载你提供的资源。旧世界若引用原有结构、专属战利品表或首领逻辑，迁移前需单独处理这些依赖。

If your server previously used bundled structures, back up `plugins/rosidis/` and the world first. The public edition loads only the resources you supply. Before migrating an existing world, account for any references to the previous structures, custom loot tables, or boss mechanics.

<a id="house"></a>

## 导入第一栋住宅 / Import your first house

以下示例使用 `demo:home` 作为导出名称，使用 `home` 作为插件目录名。请用自己的建筑操作。

The following example uses `demo:home` as the export name and `home` as the plugin directory name. Follow the steps with your own build.

### 1. 保存模板 / Save the template

1. 使用有权限的创造模式角色执行 `/minecraft:give @s minecraft:structure_block`。把结构方块放在选区外，切换到保存模式，输入 `demo:home`。  
   In Creative mode, use an account with permission to run `/minecraft:give @s minecraft:structure_block`. Place the structure block outside the selection, switch to Save mode, and enter `demo:home`.
2. 调整相对位置和大小，使边框包含地基、屋顶和门外一格空气。每个轴的长度为 1 至 48 格。若有作物，请把下方的原版耕地一起选中。  
   Adjust the relative position and size to include the foundation, roof, and one block of air outside the door. Each dimension must be between 1 and 48 blocks. Include the vanilla farmland beneath any crops.
3. 按需选择「包含实体」，检查边框后点击「保存」。在 1.21.11 的世界目录中找到 `generated/demo/structures/home.nbt`。  
   Enable “Include Entities” if needed, check the bounding box, and click “Save.” In the 1.21.11 world directory, find `generated/demo/structures/home.nbt`.

### 2. 准备文件 / Prepare the files

在 `plugins/rosidis/buildings/` 下新建 `home/`，将导出的文件复制进去并改名为 `house.nbt`。在同一目录创建 `building.yml`。模板应为 Java 版 1.21.11 导出的单调色板、GZIP 压缩 NBT 文件。

Create `home/` under `plugins/rosidis/buildings/`. Copy the exported file into it as `house.nbt` and create `building.yml` alongside it. Use a single-palette, GZIP-compressed NBT template exported from Java Edition 1.21.11.

| 路径 / Path | 用途 / Purpose |
| --- | --- |
| `plugins/rosidis/config.yml` | 全局开关 / Global settings |
| `plugins/rosidis/buildings/home/house.nbt` | 你的原始模板 / Your original template |
| `plugins/rosidis/buildings/home/building.yml` | 这栋住宅的设置 / Settings for this house |
| `plugins/rosidis/buildings/home/ce-states.json` | 含 CE 自定义方块时提供 / Required for CE custom blocks |
| `plugins/rosidis/packs/` | 可选的多模块结构包 / Optional modular structure packs |
| `plugins/rosidis/generated.zip` | 启动时生成的文件 / File generated at startup |

### 3. 设置入口 / Set the entrance

将下面的内容写入 `building.yml`。示例假定门朝北，门外空气位于模板局部坐标 `3 1 0`。请按自己的建筑修改 `entrance`。

Put the following settings in `building.yml`. This example assumes that the door faces north and that the air block outside it is at local position `3 1 0`. Adjust `entrance` to match your build.

```yaml
enabled: true
weight: 2
entrance: "3 1 0 north"
independent: true
independent-spacing: 72
independent-separation: 40
independent-frequency: 0.65
chest-loot: false
cabinet-loot: false
```

坐标从选区中 X、Y、Z 最小的角开始，起点为 `0 0 0`。选择门外最边缘的原版空气或台阶，朝向选区外。入口不能占用门或方块实体。插件会在生成副本中创建拼图连接点。

Local coordinates start at `0 0 0` in the corner with the lowest X, Y, and Z values. Choose a vanilla air block or step at the outer edge, directly outside the door, and point it outward. Doors and block entities cannot serve as the entrance. The plugin creates the jigsaw connector in the generated copy.

| 朝向 / Direction | 入口所在边界 / Required edge |
| --- | --- |
| 北 / `north` | `Z = 0` |
| 南 / `south` | `Z = 模板深度 − 1` / `Z = depth − 1` |
| 西 / `west` | `X = 0` |
| 东 / `east` | `X = 模板宽度 − 1` / `X = width − 1` |

已有拼图入口的模板可使用 `entrance: auto`。模板必须恰好包含一个朝外的水平拼图方块，顶部朝上，`name` 为 `minecraft:building_entrance`，`pool` 为 `minecraft:empty`，且已设置 `final_state`。普通门需要手动填写坐标。

Use `entrance: auto` for a template that already has a jigsaw entrance. It must contain exactly one horizontal, outward-facing jigsaw block with its top facing up, `name` set to `minecraft:building_entrance`, `pool` set to `minecraft:empty`, and a defined `final_state`. For a regular doorway, enter the coordinates manually.

<a id="settings"></a>

## 配置与战利品 / Configuration and loot

`config.yml` 的默认设置如下。  
The default `config.yml` contains these settings.

```yaml
enabled: true
craftengine: false
```

全局设置 `enabled: false` 会停用新增住宅和外部结构包。住宅目录下仍启用的箱子战利品表会继续注册，供已生成的未开箱子使用。单独暂停一栋住宅时，在它的 `building.yml` 中设置 `enabled: false`。

Setting `enabled: false` globally disables new houses and external structure packs. The plugin still registers enabled house loot tables for unopened chests in existing builds. To pause one house, set `enabled: false` in its `building.yml`.

| 住宅设置 / House setting | 中文 | English |
| --- | --- | --- |
| `enabled` | 必填，控制这栋住宅的新增生成 | Required. Controls new placements of this house |
| `weight` | 启用时必填，1 至 150。数值越高，在住宅池中被选中的机会越大 | Required when enabled. A relative weight from 1 to 150. Higher values increase the chance of selection from the house pool |
| `independent` | 默认关闭。开启后也会在 `minecraft:plains` 独立生成 | Off by default. Also allows standalone placement in `minecraft:plains` |
| `independent-spacing` | 候选网格边长，单位为区块。范围 12 至 4096，默认 72 | Candidate grid size in chunks. Range 12–4096, default 72 |
| `independent-separation` | 取值为 1 至 `spacing − 1`，默认 40 个区块 | Separation in chunks. Range 1 to `spacing − 1`, default 40 |
| `independent-frequency` | 候选点通过率，大于 0 且不超过 1，默认 0.65 | Candidate acceptance rate. Greater than 0 and at most 1, default 0.65 |
| `chest-loot` | 必填。启用后，模板中至少要有一个原版普通箱子，所有普通箱子都须是单箱 | Required. When enabled, the template must contain at least one vanilla chest, and all regular chests must be single chests |
| `cabinet-loot` | 默认关闭。为匹配的农夫乐事橱柜启用一次性食品奖励 | Off by default. Enables a one-time food reward for compatible Farmer’s Delight cabinets |

独立生成还会检查群系，并排除原版村庄候选点周围 8 个区块内的位置。`0.65` 表示候选点有 65% 的机会通过频率筛选。实际生成密度还取决于地形和其他条件。

Standalone placement also checks the biome and excludes positions within eight chunks of vanilla village candidates. A value of `0.65` gives each candidate a 65% chance of passing the frequency check. Terrain and other conditions also affect the final density.

### 箱子 / Chests

将 `building.yml` 中的 `chest-loot: false` 替换为以下配置。生成副本中的单箱会使用同一张战利品表。每个箱子只抽取一次，所有玩家共享箱内物品。

Replace `chest-loot: false` in `building.yml` with the following block. The generated chests use the same loot table. Each chest rolls its contents once, and all players share the resulting inventory.

```yaml
chest-loot: true
rolls: [2, 3]
items:
  - "minecraft:bread 8 1 2"
  - "minecraft:apple 4 1 2"
bonus-percent: 10
bonus:
  - "minecraft:emerald 1 1 1"
```

每行依次填写物品 ID、权重、最少数量和最多数量。`rolls` 在 1 至 27 之间取值，每个物品池允许 1 至 128 项，权重为 1 至 10000，物品数量为 1 至 64。`bonus-percent` 为 0 至 100，决定额外抽取一次的概率。住宅战利品配置会拒绝旗帜图案物品。

Each entry specifies the item ID, weight, minimum count, and maximum count, in that order. Set `rolls` between 1 and 27. Each pool accepts 1–128 entries, with weights of 1–10,000 and counts of 1–64. `bonus-percent` sets the percentage chance of one additional roll, from 0 to 100. House loot settings reject banner pattern items.

### CraftEngine

1. 安装 CraftEngine 26.9.2 和所需的内容包，启动一次以生成方块状态缓存。在 `plugins/rosidis/config.yml` 中设置 `craftengine: true`。  
   Install CraftEngine 26.9.2 and the required content packs. Start the server once to generate the block state cache. Set `craftengine: true` in `plugins/rosidis/config.yml`.
2. 如果模板含 `craftengine:custom_<编号>` 方块，请从**导出建筑的服务器**复制 `plugins/CraftEngine/cache/custom_block_states.json`，将副本命名为 `ce-states.json`，放在 `house.nbt` 旁。插件按完整状态名匹配目标服务器的编号。  
   If the template contains `craftengine:custom_<number>` blocks, copy `plugins/CraftEngine/cache/custom_block_states.json` from **the server that exported the build**. Save the copy as `ce-states.json` next to `house.nbt`. The plugin maps block IDs by matching complete state names on the destination server.
3. 住宅战利品中的非 `minecraft:` 物品 ID 按 CraftEngine 物品解析。启用 `cabinet-loot` 时，插件会在每栋住宅中选定一个 `farmersdelight:*_cabinet` 橱柜，尝试放入一份已注册的食品。此功能需要兼容的储物控制器、空槽位和对应食品。  
   The plugin treats item IDs outside the `minecraft:` namespace as CraftEngine items. With `cabinet-loot` enabled, it selects one `farmersdelight:*_cabinet` cabinet per house and tries to add one registered food item. This requires a compatible storage controller, an empty slot, and a matching food definition.

<a id="modules"></a>

## 多模块结构 / Modular structures

如果已有原版 Jigsaw 结构包，请将解压后的 `data/` 目录放入 `plugins/rosidis/packs/<包名>/`。例如，命名空间为 `demo` 的资源应位于 `plugins/rosidis/packs/my_pack/data/demo/`。结构包自行定义入口、拼接规则、群系和生成间距。

If you already have a vanilla jigsaw structure pack, place its extracted `data/` directory under `plugins/rosidis/packs/<pack_name>/`. For example, resources in the `demo` namespace belong under `plugins/rosidis/packs/my_pack/data/demo/`. The pack defines its own entrances, connections, biomes, and placement spacing.

| 相对命名空间的路径 / Path within the namespace | 用途 / Purpose |
| --- | --- |
| `structure/**/*.nbt` | 结构模板 / Structure templates |
| `worldgen/template_pool/**/*.json` | 拼图模块与权重 / Jigsaw pieces and weights |
| `worldgen/structure/**/*.json` | 起始池、拼接深度和适用群系 / Start pool, placement depth, and eligible biomes |
| `worldgen/structure_set/**/*.json` | 候选位置和间距 / Candidate positions and spacing |
| `worldgen/processor_list/**/*.json` | 方块处理规则 / Block processors |
| `tags/worldgen/biome/**/*.json`、`tags/worldgen/structure/**/*.json` | 群系与结构标签 / Biome and structure tags |
| `loot_table/**/*.json` | 战利品表 / Loot tables |

`**/` 表示可选的子目录。插件按原路径合并这些文件。请自行检查 JSON 引用和模板中的方块编号。住宅模式的入口转换、CE 编号映射和箱子配置只适用于 `buildings/`。重复的资源路径会导致打包失败。原版平原住宅池由住宅模式管理。

`**/` represents optional subdirectories. The plugin merges these files into one data pack, preserving their paths. Verify the JSON references and the block IDs in your templates. Entrance conversion, CE block remapping, and chest settings apply only to `buildings/`. Duplicate resource paths cause the build to fail. House mode manages the vanilla plains house pool.

<a id="verify"></a>

## 验证与排查 / Verification and troubleshooting

| 操作 / Action | 指令 / Command |
| --- | --- |
| 控制台查看启动状态 / Check startup status in the console | `rosistructgpt` |
| 游戏内查看启动状态 / Check status in the game | `/rosistructgpt` / `/rlvillage` |
| 查找独立生成的示例住宅 / Locate the example house as a standalone structure | `/minecraft:locate structure ruilin:plains_home` |
| 手动放置该独立结构，会改动当前位置的方块 / Place the standalone structure manually, changing blocks at your location | `/minecraft:place structure ruilin:plains_home ~ ~ ~` |

游戏内状态查询需要 OP、`rosistructgpt.status` 或旧权限 `ruilinvillages.status`。原版指令遵循服务器自身的权限设置。示例中的 `home` 对应建筑目录名，后两条指令要求该住宅已启用 `independent: true`。

The in-game status command requires operator access, `rosistructgpt.status`, or the legacy permission `ruilinvillages.status`. Vanilla commands use the server’s own permission settings. Replace `home` with your directory name. The last two commands require `independent: true` for that house.

- **已加载但找不到 / Loaded, but no result**  
  检查独立生成开关，前往尚未生成的平原区域。村庄住宅由道路连接点抽取，单个村庄可能没有选中你的模板。  
  Check the standalone placement setting and explore new plains chunks. Village roads select houses from a weighted pool, so an individual village may omit your template.
- **模板被拒绝 / Template rejected**  
  检查单调色板、入口、结构方块残留和耕地。住宅文件夹名须为 1 至 48 个字符，只能使用小写英文字母、数字和下划线，并以字母或数字开头。最多支持 128 个住宅目录。住宅和结构包内的单个文件上限为 8 MiB，住宅 NBT 解压后上限为 16 MiB。  
  Check the palette, entrance, leftover structure blocks, and farmland. House directory names must contain 1–48 lowercase letters, digits, or underscores and start with a letter or digit. The plugin accepts up to 128 house directories. Each file in a house directory or structure pack is limited to 8 MiB. Decompressed house NBT is limited to 16 MiB.
- **无法读取原版住宅池 / Vanilla house pool unavailable**  
  若核心隔离了原版资源，请从 Minecraft 1.21.11 游戏 JAR 中提取 `data/minecraft/worldgen/template_pool/village/plains/houses.json`，保存到 `plugins/rosidis/base/houses.json`。若其他数据包也写入同一路径，请先解决覆盖冲突。  
  If the server isolates vanilla resources, extract `data/minecraft/worldgen/template_pool/village/plains/houses.json` from the Minecraft 1.21.11 game JAR and save it as `plugins/rosidis/base/houses.json`. Resolve any conflicts with data packs that override the same pool.

<a id="build"></a>

## 从源码构建 / Build from source

使用 JDK 21 和 Maven 3.9，在包含 `pom.xml` 的目录执行以下命令。  
With JDK 21 and Maven 3.9, run the following command in the directory containing `pom.xml`.

```sh
mvn clean verify
```

构建产物为 `target/RosiStructGPT-1.5.0.jar`。Maven 会下载编译和测试依赖，包括可选集成所需的 CraftEngine API。运行时只使用原版内容的服务器可以单独安装本插件。

The build produces `target/RosiStructGPT-1.5.0.jar`. Maven downloads the build and test dependencies, including the CraftEngine API for the optional integration. Servers using only vanilla content can run this plugin on its own.

## 许可证与参考资料 / License and references

本项目由 **Rosidis/罗西迪斯** 发布，采用 [MIT 许可证](LICENSE)。使用、修改和分发本项目时，请在软件副本或其主要部分中保留版权和许可声明。第三方软件与建筑素材适用各自的许可证。

**Rosidis/罗西迪斯** publishes this project under the [MIT License](LICENSE). When using, modifying, or distributing the software, retain the copyright and permission notices in all copies or substantial portions. Third-party software and builds are subject to their own licenses.

[Paper 数据包注册 API / Paper data pack registration API](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/datapack/DatapackRegistrar.html) · [Folia API](https://jd.papermc.io/folia/1.21.11/) · [CraftEngine 26.9.2](https://modrinth.com/plugin/craftengine/version/mwFiNxVO) · [Minecraft Java Edition 1.21.11](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-11)
