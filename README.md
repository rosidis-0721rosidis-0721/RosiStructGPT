# RosiStructGPT

**让玩家在探索世界时，遇见彼此亲手建造的房屋。**

**Let players discover each other’s builds as they explore the world.**

v1.10.0 · Minecraft Java Edition **1.21.11** · Java **21** · Paper / Folia · [MIT](LICENSE) · **Rosidis/罗西迪斯**

**主要制作人 / Main creators**  Rosidis/罗西迪斯 · ChatGPT（AI 协作开发 / AI-assisted development）

[项目初衷 / Motivation](#why) · [安装 / Installation](#install) · [导入住宅 / Import a house](#house) · [配置 / Configuration](#settings) · [多模块结构 / Modular structures](#modules) · [验证 / Verification](#verify) · [构建 / Build](#build)

## 1.10.0 更新 / Changes in 1.10.0

[本次更新与配置 / Changelog and configuration](CHANGELOG.md) · 场地残留清理、可选追击与新增警示技能。 / Anchor reconciliation, optional pursuit and additional telegraphed skills.

## 1.9.1 更新 / Changes in 1.9.1

[下载 JAR / Download](https://github.com/rosidis-0721rosidis-0721/RosiStructGPT/releases/tag/v1.10.0) · [交互首领 / Encounters](#encounters) · [图鉴联动 / Journal integration](#journal)

**[格式 2 与多轮挑战教程 / Format 2 and multi-round encounters](GUIDE-1.9.1.md)**

公开版不附带建筑、内容包、皮肤或预设首领。插件文件放在 `plugins/`，数据目录为 **`plugins/rosidis/`**，内容包放在 **`plugins/rosidis/packs/`**。

The public build includes no structures, content packs, skins or preset bosses. Put the JAR in `plugins/`. It uses **`plugins/rosidis/`** for its data and **`plugins/rosidis/packs/`** for your content packs.

| 中文 | English |
|---|---|
| 格式 2 将原生拼图池、模板、生成配置和容器战利品表纳入版本管理。启动时检查资源引用、维度和生成规则。 | Format 2 adds versioned packs for native jigsaw pools, templates, placement rules and container loot tables. Startup checks cover references, dimensions and placement. |
| 首领可配置多材料复召、逐轮成长、胜场解锁、范围技能、阶段台词及额外奖励。支持自备已签名的皮肤和客户端装备模型。 | Encounters support multi-item recalls, scaling stats, staged chest unlocks, area attacks, phase dialogue and extra drops. Authors can supply signed skins and client-side equipment models. |
| 继续支持格式 1、旧式模块和 RosiCodex 0.4.0。首次升级请备份世界及插件目录。 | Format 1, legacy modules and RosiCodex 0.4.0 remain supported. Back up your worlds and plugin data before upgrading. |

### 1.7.0 更新回顾 / Previously in 1.7.0

| 中文 | English |
|---|---|
| 新增格式 1 内容包。一个 ZIP 或目录可以声明作者、版本、依赖、模板、生成规则、战利品、交互首领和可选图鉴页。 | Format 1 packs combine author details, versions, dependencies, templates, placement rules, loot, encounters and optional journal entries in a ZIP or directory. |
| 独立保存服主覆盖项，检查包依赖和资源冲突。校验失败时尝试恢复上次有效快照。 | Server overrides are stored separately. Dependency and resource checks run before registration. If validation fails, the loader attempts to restore the last valid snapshot. |
| 场地重叠检测只检查相关区块。保留 1.6.1 的住宅、原生模块和首领存档。 | Encounter overlap checks use a chunk index. Houses, raw modules and saved encounters from 1.6.1 remain supported. |

[内容包教程 / Pack guide](#format1) · [升级与回退 / Upgrades and recovery](#restore)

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

1. 备份世界并停服，将 `RosiStructGPT-1.10.0.jar` 放入 `plugins/`。同一时间只安装一个版本。  
   Back up the world, stop the server, and place `RosiStructGPT-1.10.0.jar` in `plugins/`. Keep only one version of the plugin in that directory.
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

全局设置 `enabled: false` 会暂停住宅和格式 1、2 内容包的新增生成，并停止加载旧式原生模块。住宅目录下仍启用的箱子战利品表会继续注册，供已生成的未开箱子使用。单独暂停一栋住宅时，在它的 `building.yml` 中设置 `enabled: false`。

Setting `enabled: false` globally pauses new placements for houses and packs in either format and disables legacy raw modules. The plugin still registers enabled house loot tables for unopened chests in existing builds. To pause one house, set `enabled: false` in its `building.yml`.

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

<a id="format1"></a>

## 格式 1 内容包 / Format 1 packs

1. 用 1.21.11 结构方块保存自己的模板，关闭“包含实体”。每个模板使用单调色板，每轴 1 至 48 格。将作品保存为 `templates/main.nbt`。  
   Save your own template with a 1.21.11 structure block and turn off **Include entities**. Use a single palette and a size of 1–48 blocks on each axis. Save the file as `templates/main.nbt`.
2. 在同级的包根目录编写 `pack.yml`。以下字段仅演示格式。替换作者、许可和标识，自己提供模板。  
   Create `pack.yml` at the pack root alongside the templates directory. The following schema illustrates the fields. Set your own author, license and IDs and supply your own template.
3. 将目录或 ZIP 放入 **`plugins/rosidis/packs/`**。ZIP 根部应直接看到 `pack.yml` 和 `templates/`。同一包只放一份。完整重启并在控制台执行 `rosistructgpt packs`。  
   Place the directory or ZIP in **`plugins/rosidis/packs/`**. The archive root must contain `pack.yml` and `templates/` directly. Install one copy per pack. Restart the server and run `rosistructgpt packs` in the console.

```yaml
format: 1
id: example:collection
version: '1.0.0'
authors: ['<author>']
license: '<license>'
requires:
  minecraft: '1.21.11'
structures:
  entry:
    name: '<display name>'
    template: templates/main.nbt
    section: overworld
    biomes: [minecraft:plains]
    spacing: 80
    separation: 40
    frequency: 0.5
    journal:
      icon: MAP
      story: '<text>'
      secret: '<hidden text>'
      unlock: {visits: 'example:entry', count: 3}
```

| 字段 / Field | 中文 | English |
|---|---|---|
| `id` | 包名与内容名分开。上例生成键为 `example:entry`。每段以小写字母开头，最多 32 个小写字母、数字或下划线。保留 `minecraft`、`ruilin`、`rosistructgpt`。 | Pack and content IDs are distinct. The example registers `example:entry`. Each part starts with a lowercase letter and allows up to 32 lowercase letters, digits or underscores. The namespaces `minecraft`, `ruilin` and `rosistructgpt` are reserved. |
| `requires` | `packs` 和 `plugins` 分别将包 ID 和插件名映射到最低三段版本。插件值 `'*'` 只检查存在。启动前检查同目录 JAR 元数据，仍需检查实际启用状态。 | `packs` and `plugins` map pack IDs and plugin names to minimum three-part versions. For plugins, `'*'` checks presence only. Startup reads nearby JAR metadata. Verify that each dependency actually starts. |
| `section`, `biomes`, `height` | 支持 overworld、end、nether。列出对应原版群系。默认生成在地表，指定 height 则使用绝对高度。下界必须指定。 | Use overworld, end or nether and list matching vanilla biomes. Placement defaults to the surface. An explicit height is absolute and is required in the Nether. |
| `spacing`, `separation`, `frequency`, `salt` | 网格 12–4096 区块，间隔为正且小于网格。频率大于 0 且不超过 1，作用于候选点。盐值默认从 ID 推导。 | Grid spacing is 12–4096 chunks. Separation must be positive and smaller than spacing. Frequency is a candidate probability above 0 and at most 1. Salt defaults to a value derived from the ID. |
| `parts`, `depth` | 可选子池写作 `parts: {part: templates/part.nbt}`。模板中的拼图池填写 `example:part`。每池一个刚性模板，深度 1–7，中心距离限制 96 格。 | An optional child pool uses `parts: {part: templates/part.nbt}`. Set the jigsaw pool in the template to `example:part`. Each pool uses one rigid template. Depth is 1–7 and the center distance limit is 96 blocks. |
| `loot` | 在建筑下添加 `loot: {rolls: [1, 2], items: ['minecraft:bread 1 1 2']}`。物品行依次为 ID、权重、最小和最大数量。可加 bonus-percent 和 bonus。每个单箱、木桶使用同一张表。 | Add `loot: {rolls: [1, 2], items: ['minecraft:bread 1 1 2']}` under the structure. Item rows specify ID, weight, minimum and maximum count. Optional fields are bonus-percent and bonus. All single chests and barrels share the table. |
| `boss` | 在建筑下添加 `boss: {id: actor, at: [0, 1, 0], profile: {appearance: HUSK, mode: JOIN}}`。坐标为主模板内的脚部位置，请按实际结构调整。需有支撑和连续三格已保存的空气。 | Add `boss: {id: actor, at: [0, 1, 0], profile: {appearance: HUSK, mode: JOIN}}` under the structure. Adjust the local foot position to your root template. Provide a supporting block and three consecutive saved air cells. |
| `journal` | 建筑和首领均可指定名称、图标、规则、故事、掉落说明和解锁条件。首领继承建筑板块。建筑设置 `codex: false` 可排除这两页。 | Structures and bosses can define names, icons, rules, stories, loot summaries and unlock conditions. Bosses inherit their parent’s section. Set `codex: false` on the structure to omit both pages. |

只安装可信内容。格式 1 只接受清单和模板，清除普通方块实体数据，包括预装物品和告示牌文字。它保留必要的拼图字段并按配置注入战利品和标记。CE 方块重映射仍走住宅导入流程。CE 物品需要启用 `craftengine` 并安装对应物品定义。未启用 `unlock-after` 时，核心箱偏移按世界轴计算，请检查模板旋转后的对应位置。

Use trusted packs only. Format 1 accepts only the manifest and templates. It strips ordinary block entity data, including prefilled inventories and sign text. It preserves essential jigsaw fields and adds configured loot and markers. Use the house importer for CE block remapping. CE items require `craftengine` and the matching item definitions. By default, core chest offsets use world axes, so check each template rotation.

<a id="restore"></a>

### 升级与回退 / Upgrades and recovery

- 停服后备份世界和插件目录。替换作者包，保留包 ID、建筑 ID 和首领 ID。配置覆盖文件为 `plugins/rosidis/overrides/example.collection.yml`。例如 `structures: {entry: {spacing: 112}}`。仅覆盖已有字段，列表整项替换。  
  Stop the server and back up worlds and plugin data. Replace the author pack while keeping pack, structure and boss IDs stable. In `plugins/rosidis/overrides/example.collection.yml`, use a patch such as `structures: {entry: {spacing: 112}}`. Override existing fields only. Lists are replaced in full.
- 版本降低、重复 ID、缺少依赖或旧场地仍引用已移除的首领时，检查 `rosistructgpt packs` 和日志。校验失败会尝试恢复 `pack-state/current.zip` 中整组已通过校验的格式 1 和格式 2 包。快照不包含世界和玩家进度。恢复旧版时还原同一份完整备份。  
  If a downgrade, duplicate ID, missing dependency or removed boss referenced by a saved site causes an error, check `rosistructgpt packs` and the logs. On validation failure, the loader tries the last accepted batch of format 1 and format 2 packs in `pack-state/current.zip`. Snapshots exclude worlds and player progress. To roll back, restore a complete matching backup.
- 图鉴通过 `codexJournalV1()` 读取 YAML，通过 `contentVersionsV1()` 获取包版本。两款插件分别校验配置。  
  The journal reads YAML through `codexJournalV1()` and obtains pack versions from `contentVersionsV1()`. Each plugin validates its own configuration.

<a id="modules"></a>

## 无清单的旧式多模块结构 / Legacy modular structures without a manifest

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

`**/` 表示可选的子目录。插件按原路径合并这些文件。请自行检查 JSON 引用和模板中的方块编号。住宅模式的入口转换、CE 编号映射和旧版箱子配置只适用于 `buildings/`。重复的资源路径会导致打包失败。原版平原住宅池由住宅模式管理。

`**/` represents optional subdirectories. The plugin merges these files into one data pack, preserving their paths. Verify the JSON references and the block IDs in your templates. Entrance conversion, CE block remapping, and legacy chest settings apply only to `buildings/`. Duplicate resource paths cause the build to fail. House mode manages the vanilla plains house pool.

<a id="encounters"></a>

## 交互首领 / Interactive encounters

默认文件 `plugins/rosidis/encounters.yml` 只有空的 `profiles: {}`。需要交互时，替换以下占位符后完整重启。模板 ID 由 1 至 32 个小写字母、数字或下划线组成。

The default file, `plugins/rosidis/encounters.yml`, contains an empty `profiles: {}` map. To enable encounters, replace the placeholders below and restart the server. Use 1 to 32 lowercase letters, digits or underscores for each profile ID.

```yaml
profiles:
  <profile_id>:
    name: "<display name>"
    appearance: MANNEQUIN
    mode: JOIN
    dialogue: ["<opening line>"]
    reply: "<reply to {player}>"
    start-lines: ["<opening A>", "<opening B>"]
    defeat-lines: ["<defeat A>", "<defeat B>"]
    countdown: 5
    reset-seconds: 30
    max-revivals: 0
```

| 字段 / Field | 中文 | English |
|---|---|---|
| `start-lines` / `defeat-lines` | 可选。分别在开战和首领战败时抽取一句。每项支持 1 至 8 句，`{boss}` 代入首领名。原 `dialogue` 仍按顺序显示。 | Optional. One line is selected at the start of combat and one when the boss falls. Each list accepts 1–8 lines. Use `{boss}` for the boss name. The original `dialogue` still plays in order. |
| `countdown` | 报名倒计时为 1 至 60 秒，默认 5 秒。 | The registration countdown accepts 1–60 seconds and defaults to 5. |
| `mode` | `SOLO` 仅首位确认者，`JOIN` 每人自行确认，`PUBLIC` 开战后场内生存及冒险玩家均可参与。 | `SOLO` admits the first player to confirm. `JOIN` requires individual consent. `PUBLIC` includes survival and adventure players in the area once the fight starts. |
| `appearance` | 可选 `MANNEQUIN`、`HUSK`、`SKELETON`、`WITHER_SKELETON`、`ZOMBIE`、`VINDICATOR`、`PILLAGER`。 | Choose any of the seven entity types listed on the left. |
| `health` / `damage` / `interval-ticks` | 生命、基础伤害和攻击间隔默认 180、9、40 刻。 | Health, base damage and attack interval default to 180, 9 and 40 ticks respectively. |
| `radius` / `below` / `above` | 中心向 X、Z 两侧及下方、上方扩展的方块数，默认 10、3、8。 | Horizontal extent along each axis, depth below the center and height above it. Defaults are 10, 3 and 8 blocks. |
| `max-revivals` | 0 禁用复召，正数为上限，−1 不限次数。 | Use 0 to disable recalls, a positive integer to cap them or −1 for unlimited recalls. |
| `cost` / `amount` / `reward` / `quantity` | 复召材料和数量、击败奖励和数量。使用原版 Material 名称。 | Recall material and count, followed by the victory reward and count. Use vanilla Material names. |

1. 管理员需要 OP 或 `rosistructgpt.arena.admin`。站在场地中心，确保脚部起有三格空间，执行 `/rosistructgpt arena create <profile_id>`。这会登记和保护已有场地。也可在自备的原版结构包内加入带 `rosistructgpt.arena.<profile_id>` 标签的 marker 实体。  
   Operators and users with `rosistructgpt.arena.admin` can stand at the intended center with three clear blocks starting at their feet and run `/rosistructgpt arena create <profile_id>`. This registers and protects an existing area. Alternatively, include a marker entity tagged `rosistructgpt.arena.<profile_id>` in your own vanilla structure pack.
2. 玩家右键首领或在 6 格内执行 `/rschallenge`，点击个人聊天选项。默认胜利后解除保护。启用 `unlock-after` 时，场地保护持续到最终胜利。若允许复召，在中心 5 格内主手持足额普通材料，执行 `/rschallenge recall`。已开启的箱子不会补货。  
   Right-click the boss or use `/rschallenge` within six blocks and select a personal chat option. By default, victory releases protection. With `unlock-after`, protection lasts until the final victory. If recalls are enabled, hold the required plain items in your main hand within five blocks of the center and run `/rschallenge recall`. Opened chests do not refill.
3. 在场内执行 `/rosistructgpt arena info` 检查状态。将 `info` 换成 `core` 或 `uncore` 标记或取消标记瞄准的容器，`reset` 重置未完成的战斗，`limit <数字|default>` 设置次数上限，`remove confirm` 删除登记和保护。备份 `plugins/rosidis/encounters/sites/`，保持已有记录引用的模板 ID 不变。  
   In the area, run `/rosistructgpt arena info` to check status. Replace `info` with `core` or `uncore` to mark or unmark a targeted container, `reset` to reset an unfinished fight, `limit <number|default>` to set a local cap, or `remove confirm` to delete the registration and protection. Back up `plugins/rosidis/encounters/sites/` and preserve profile IDs referenced by saved sites.

首领名称来自 `name`。本插件只改写可归因于受管首领的死亡消息。服务器隐藏死亡消息时不会另发公告，其他死亡播报插件可能改变最终显示。

The name comes from `name`. The plugin updates only death messages attributable to managed bosses. It respects hidden death messages. Other plugins may change the final text.

<a id="journal"></a>

## 与 RosiCodex 联动 / Connecting RosiCodex

1. 安装本版和 [RosiCodex 0.4.0](https://github.com/rosidis-0721rosidis-0721/RosiCodex/releases/tag/v0.4.0)，在 `plugins/RosiCodex/catalog.yml` 保留 `auto-sync: true`。两款插件都可以独立运行。  
   Install this release alongside [RosiCodex 0.4.0](https://github.com/rosidis-0721rosidis-0721/RosiCodex/releases/tag/v0.4.0). Keep `auto-sync: true` in `plugins/RosiCodex/catalog.yml`. Either plugin can also run independently.
2. 添加启用的住宅或含 `worldgen/structure/*.json` 的模块，完整重启后在控制台运行 `rosistructgpt` 和 `rosicodex status`。游戏内用 `/codex` 浏览。单独的 NBT、模板池或群系标签不会各自创建条目。  
   Add an enabled house or a module with a `worldgen/structure/*.json` definition, restart and run `rosistructgpt` and `rosicodex status` in the console. Browse with `/codex`. NBT files, template pools and biome tags alone do not create entries.
3. 在 `building.yml` 中可选填 `codex-name`、`codex-where`、`codex-rules`、`codex-story`、`codex-loot` 和 `codex-secret`。设置 `codex: false` 可排除该住宅。手写的相同条目 ID、结构键或箱子战利品表优先。仅加入村庄的房屋可通过专属箱子战利品表或管理员登记识别。  
   Optional `building.yml` fields are `codex-name`, `codex-where`, `codex-rules`, `codex-story`, `codex-loot` and `codex-secret`. Set `codex: false` to exclude a house. Matching manual IDs, structure keys or chest loot tables take priority. Village-only houses can be detected through a dedicated chest loot table or manual registration.
4. 为图鉴中的手写建筑条目配置首领时，设置 `detect: "encounter:<profile_id>"` 并将 `parent` 指向手写的建筑 ID。同步只在本服内存中进行，不上传建筑、坐标或玩家记录。  
   To associate a boss with a manually defined journal entry, set `detect: "encounter:<profile_id>"` and point `parent` to the manual structure ID. Sync runs locally in memory. It never uploads builds, coordinates or player records.

<a id="verify"></a>

## 验证与排查 / Verification and troubleshooting

| 操作 / Action | 指令 / Command |
| --- | --- |
| 控制台查看启动状态 / Check startup status in the console | `rosistructgpt` |
| 游戏内查看启动状态 / Check status in the game | `/rosistructgpt` / `/rlvillage` |
| 查找独立生成的示例住宅 / Locate the example house as a standalone structure | `/minecraft:locate structure ruilin:plains_home` |
| 手动放置该独立结构，会改动当前位置的方块 / Place the standalone structure manually, changing blocks at your location | `/minecraft:place structure ruilin:plains_home ~ ~ ~` |

游戏内状态查询需要 OP、`rosistructgpt.status`、`rosistructgpt.arena.admin` 或旧权限 `ruilinvillages.status`。原版指令遵循服务器自身的权限设置。示例中的 `home` 对应建筑目录名，后两条指令要求该住宅已启用 `independent: true`。

The in-game status command requires operator access, `rosistructgpt.status`, `rosistructgpt.arena.admin`, or the legacy permission `ruilinvillages.status`. Vanilla commands use the server’s own permission settings. Replace `home` with your directory name. The last two commands require `independent: true` for that house.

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

构建产物为 `target/RosiStructGPT-1.10.0.jar`。Maven 会下载编译和测试依赖，包括可选集成所需的 CraftEngine API。运行时只使用原版内容的服务器可以单独安装本插件。

The build produces `target/RosiStructGPT-1.10.0.jar`. Maven downloads the build and test dependencies, including the CraftEngine API for the optional integration. Servers using only vanilla content can run this plugin on its own.

## 许可证与参考资料 / License and references

本项目由 **Rosidis/罗西迪斯** 发布，采用 [MIT 许可证](LICENSE)。使用、修改和分发本项目时，请在软件副本或其主要部分中保留版权和许可声明。第三方软件与建筑素材适用各自的许可证。

**Rosidis/罗西迪斯** publishes this project under the [MIT License](LICENSE). When using, modifying, or distributing the software, retain the copyright and permission notices in all copies or substantial portions. Third-party software and builds are subject to their own licenses.

[Paper 数据包注册 API / Paper data pack registration API](https://jd.papermc.io/paper/1.21.11/io/papermc/paper/datapack/DatapackRegistrar.html) · [Folia API](https://jd.papermc.io/folia/1.21.11/) · [CraftEngine 26.9.2](https://modrinth.com/plugin/craftengine/version/mwFiNxVO) · [Minecraft Java Edition 1.21.11](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-11)
