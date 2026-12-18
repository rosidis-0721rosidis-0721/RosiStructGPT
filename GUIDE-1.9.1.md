# RosiStructGPT 1.9.1 · 作者指南 / Creator guide

[安装与基础教程 / Installation and basics](README.md#install) · [格式 1 / Format 1](README.md#format1) · [图鉴联动 / Journal integration](README.md#journal)

## 更新现有服务器 / Upgrading a server

1. 停服并备份世界及 `plugins/rosidis/`。用公开版 `RosiStructGPT-1.9.1.jar` 替换旧公开版 JAR。保留原来的目录、包 ID、场地记录和覆盖文件。  
   Stop the server and back up your worlds and `plugins/rosidis/`. Replace the previous public JAR with `RosiStructGPT-1.9.1.jar`. Keep the existing directories, pack IDs, site records and overrides.
2. 面向 Minecraft Java 1.21.11、Java 21 和支持数据包发现事件的 Paper 或 Folia 服务端。先检查现有内容的依赖。专属首领和定制脚本需要原有的运行环境。  
   This build targets Minecraft Java 1.21.11, Java 21 and Paper or Folia servers with data pack discovery support. Check your content dependencies first. Custom scripts and server-specific bosses still require their original runtime.
3. 全新安装不生成额外建筑。把自备内容放入 **`plugins/rosidis/packs/`**，完整重启后在控制台执行 `rosistructgpt packs`。确认日志中的包版本，若使用了回退快照，先修正新包。自然生成只发生在新区块。  
   A clean installation adds no buildings. Put your content in **`plugins/rosidis/packs/`**, restart fully and run `rosistructgpt packs` in the console. Check the reported version. If the loader restored a snapshot, fix the new pack first. Natural placement applies only to newly generated chunks.

## 格式 2 / Format 2

已有原生拼图文件时，使用格式 2。只有单一模板和简单配置时，可继续使用格式 1。下面只演示字段，模板和 JSON 由作者提供。

Use format 2 for existing native jigsaw files. Format 1 still works for a single template with simple settings. The example shows the schema only. Supply your own templates and JSON files.

```yaml
format: 2
id: example:collection
version: '1.0.0'
authors: ['<author>']
license: '<license>'
requires:
  minecraft: '1.21.11'
structures:
  entry:
    name: '<display name>'
    section: overworld
    codex: true
    journal:
      where: '<location>'
      rules: '<placement rules>'
    encounter:
      id: actor
      profile:
        appearance: HUSK
        mode: JOIN
        max-revivals: 1
        costs: {GOLD_INGOT: 3, AMETHYST_SHARD: 2}
        health-step: 20
        damage-step: 1
        skills: [RING, CROSS, GATHER]
        core: ['2 0 0', '3 0 0']
        unlock-after: [1, 2]
        bonus-drops:
          - {item: EMERALD, min: 1, max: 2, chance: 0.5, from: 2, until: 2}
```

ZIP 或目录根部放 `pack.yml` 和 `data/`，不要多套一层目录。清单中的 `entry` 对应 `data/example/worldgen/structure/entry.json`。下表以 `data/example/` 为起点。所有 ID 引用应在同一包内，原版空池和空处理器除外。

Place `pack.yml` and `data/` at the root of the ZIP or directory. The key `entry` maps to `data/example/worldgen/structure/entry.json`. Paths below are relative to `data/example/`. Keep structure, pool, template and loot references within the pack, except for vanilla empty pools and processors.

| 路径 / Path | 中文 | English |
|---|---|---|
| `worldgen/structure/*.json` | 使用 `minecraft:jigsaw`、明确的原版群系列表、起始池、深度 0–7 和中心距离 1–116。群系须与 `overworld`、`nether` 或 `end` 板块一致。 | Use `minecraft:jigsaw`, an explicit list of vanilla biomes, a start pool, depth 0–7 and a center distance of 1–116. Match all biomes to the declared section. |
| `worldgen/structure_set/*.json` | 每个结构至少加入一个结构集。使用 `minecraft:random_spread`，间距 12–4096 区块，分隔值为正且小于间距，频率大于 0 且不超过 1。盐值不可重复。 | Include each structure in a set. Use `minecraft:random_spread`, spacing of 12–4096 chunks, positive separation below spacing, a frequency in (0, 1] and a unique salt. |
| `worldgen/template_pool/*.json` | 每池 1–64 个刚性 `minecraft:single_pool_element`，权重 1–150。回退池及处理器均用 `minecraft:empty`。 | Use 1–64 rigid `minecraft:single_pool_element` entries per pool with weights of 1–150. Set fallback and processors to `minecraft:empty`. |
| `structure/**/*.nbt` | 数据版本 4671，单调色板，每轴 1–48 格。每个模板至多 32 个实体，仅允许村民、猫、铁傀儡、猪灵、炽足兽、疣猪兽及指定标记。 | Use DataVersion 4671, one palette and 1–48 blocks per axis. Each template accepts up to 32 entities from the supported list of villagers, cats, iron golems, piglins, striders, hoglins and designated markers. |
| `loot_table/chests/**/*.json` | 箱子或木桶的 `LootTable` 指向本包的 `example:chests/...`。使用容器战利品表和物品条目，条目函数只允许 `minecraft:set_count`。 | Point a chest or barrel’s `LootTable` to `example:chests/...` in this pack. Use chest loot tables with item entries. The only supported entry function is `minecraft:set_count`. |

仅安装可信内容。格式 2 支持原生数据包的一个子集，导入会清理实体和方块实体数据。原版注册表还会检查 JSON 和生成限制。使用 CE 物品时，请启用 `craftengine` 并安装对应物品定义。

Install only trusted content. Format 2 supports a subset of vanilla data packs and filters entity and block entity data. Minecraft applies additional registry and placement checks. For CE items, enable `craftengine` and install the matching item definitions.

## 可选首领与图鉴 / Optional encounters and journal entries

不使用首领时，删除整个 `encounter` 节点和对应标记。使用上例时，在只生成一次的起始模块内保存一个 `minecraft:marker`，唯一标签为 `rosistructgpt.arena.example:actor`。标记位置须包含在模板的方块列表中。脚下放实心方块，脚部起预留三格空气。保存时勾选包含实体。

To omit the boss, remove the entire `encounter` node and its marker. For the example, save one `minecraft:marker` with the sole tag `rosistructgpt.arena.example:actor` in a start piece that appears once. Include the marker position in the template’s block list. Provide a solid floor and three air blocks starting at foot level. Enable **Include entities** when saving.

下表适用于格式 2 的 `encounter.profile`、格式 1 的 `boss.profile` 和 `plugins/rosidis/encounters.yml` 中的个人配置。

The following options apply to `encounter.profile` in format 2, `boss.profile` in format 1 and individual profiles in `plugins/rosidis/encounters.yml`.

| 字段 / Field | 中文 | English |
|---|---|---|
| `costs` | 1–8 种原版材料，每种 1–2304 件。与旧字段 `cost`、`amount` 二选一。队员可分批交付，场地分别保存进度。 | Use 1–8 vanilla materials, 1–2304 of each. Omit the old `cost` and `amount` fields when using this map. Players can contribute in installments. Each site saves its own progress. |
| `core`, `unlock-after` | 两个列表一一对应，坐标相对场地中心。示例中首胜开放第一个箱子，再胜开放第二个并解除保护。绕竖轴旋转 90° 的等价位置共用阈值。必须设置有限复召次数。 | Match each relative chest offset to a win threshold. In the example, the first win opens one chest. The second opens the other and ends site protection. Quarter-turn rotations share a threshold. A finite recall limit is required. |
| `health-step`, `damage-step`, `regen` | 每次复召增加生命和伤害，最终上限分别为 1024 和 100。每秒回复 0–50 点，进入最后四分之一血量阶段后停止。 | Each recall increases health and damage up to 1024 and 100 respectively. Regeneration restores 0–50 health per second until the final quarter of the health bar. |
| `skills` | 最多 8 项，依次释放，提前 40 游戏刻预警。`RING` 躲避环带，`CROSS` 避开十字，`GATHER` 进入内圈。 | List up to eight attacks in rotation. Each gives 40 ticks of warning. Avoid the band for `RING`, leave the axes for `CROSS` and enter the inner circle for `GATHER`. |
| `phase-lines`, `recall-lines` | 各可提供 1–8 条候选语句。阶段切换支持 `{phase}` 与 `{player}`。 | Supply 1–8 alternatives per list. Phase messages accept `{phase}` and `{player}`. |
| `bonus-drops` | 至多 16 行额外掉落。轮次从 1 开始，`from`、`until` 均含端点，`chance` 为 0–1。数量不得超过物品堆叠上限。 | Define up to 16 extra drops. Rounds start at 1. Both bounds are inclusive. Set `chance` between 0 and 1 and respect the item’s stack limit. |
| `skin-file`, `wing-model` | 仅限 `MANNEQUIN`。皮肤名对应 `plugins/rosidis/skins/<name>.yml`，填写已签名的 `value` 与 `signature`。模型使用客户端已有的装备资源 ID，仅供显示。 | For `MANNEQUIN` only. A skin file name resolves to `plugins/rosidis/skins/<name>.yml` containing signed `value` and `signature` fields. The optional model ID references an existing client equipment asset for display only. |

玩家右键首领确认挑战。首胜后，在中心 5 格内主手持未改动的材料，右键中心脚下的方块，或执行 `/rschallenge recall`。材料交齐后，再次与首领交互。开过的箱子不会补货。

Right-click the boss to confirm a challenge. After the first win, stand within five blocks of the center with plain materials in your main hand. Right-click the block beneath the center or run `/rschallenge recall`. Interact with the boss again once the cost is paid. Opened chests do not refill.

可选安装 RosiCodex 0.4.0，在 `plugins/RosiCodex/catalog.yml` 保留 `auto-sync: true`。重启后用 `rosicodex status` 和 `/codex` 检查。结构的 `codex: false` 会同时隐藏关联首领。升级时保留条目 ID，以延续玩家进度。

For optional journal integration, install RosiCodex 0.4.0 and keep `auto-sync: true` in `plugins/RosiCodex/catalog.yml`. After restarting, check `rosicodex status` and `/codex`. Setting `codex: false` on the structure hides its boss page as well. Preserve entry IDs across upgrades to retain player progress.
