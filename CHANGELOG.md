# 1.10.0 · 更新记录 / Changelog

- **场地实体清理 / Encounter actor reconciliation**：生成交互实体前及正式开战时，仅在已加载、当前线程拥有的中心区块内清理符合插件标记的、未登记的旧实体。不清除正常战斗实体。 / Before spawning and at the start of a fight, remove matching orphaned plugin actors at the loaded, region-owned anchor. Active tracked actors are preserved.
- **平地追击 / Flat-floor pursuit**：新增布尔字段 `pursuit`（默认 false）。启用后，首领在有支撑且无阻挡的平坦场地内追击；只在 3 格内使用基础攻击。退出战斗恢复中心位置。移动检查不主动加载区块。 / The optional Boolean `pursuit` defaults to false. When enabled, the actor pursues players on supported, unobstructed flat ground and uses its basic attack within three blocks. Resetting the fight returns it to the anchor. Movement checks never request chunks.
- **技能区形 / Attack areas**：`OUTER` 与 `CENTER` 加入已有的警示技能循环，可与原有 RING、CROSS、GATHER 组合。 / Add OUTER and CENTER to the telegraphed attack cycle alongside RING, CROSS and GATHER.
- **兼容与边界 / Compatibility and scope**：继续支持格式 1 和 2，以及原有图鉴接口。不附带任何建筑、定制首领、皮肤、剧情或专用战利品。该公开版不是服务器专用版的直接替代品。 / Formats 1 and 2 and the existing journal interfaces remain supported. No builds, bespoke boss definitions, skins, stories or custom loot are bundled. This public build is not a direct replacement for a server-specific edition.

## 配置示例 / Configuration example

在现有内容包中的 `encounter.profile` 或 `plugins/rosidis/encounters.yml` 内的某个 profile 增加以下字段；不要覆盖其他必要字段。 / Add these fields to a profile in an existing content pack under `encounter.profile`, or to a profile in `plugins/rosidis/encounters.yml`. Keep all other required settings.

```yaml
pursuit: true
skills: [RING, OUTER, CENTER, CROSS]
```

技能以中心为基准，警示时间两秒。R 为场地配置半径与 16 的较小值。 / Skills are centered on the arena anchor with a two-second warning. R is the configured arena radius, capped at 16.

| Key | 中文 | English |
|---|---|---|
| OUTER | 距中心大于 0.7R 受到伤害 | Damages players beyond 0.7R |
| CENTER | 距中心小于 0.6R 受到伤害 | Damages players within 0.6R |

追击用于平坦、封闭、地面坚实且有足够净空的战斗平台；不是通用跨楼层寻路。默认静止模式不变。完整重启才能应用结构配置。 / Pursuit is intended for flat, enclosed arenas with solid floors and enough clearance, not general multi-level pathfinding. Stationary behavior remains the default. Restart fully to apply structure configuration.

目标版本 / Target: Minecraft Java 1.21.11, Java 21, Paper/Folia. 离线编译及测试不等同于实际服务端验证。 / Offline compilation and tests are not a substitute for runtime verification on the intended server build.
