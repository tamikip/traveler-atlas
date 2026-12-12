# 任务数据包（0.9.0）

任务由服务器读取，单人游戏同样适用。J 面板、任务追踪、开启/完成提示从服务器同步的定义渲染。客户端不判定完成、不决定扣物品或奖励。内置古城任务和 11 个界面占位任务都在数据 JSON 中。

## 放置与加载

```text
世界存档/datapacks/my-quests/
  pack.mcmeta
  data/my_story/traveler_atlas/quests/wood.json
```

`pack.mcmeta`：

```json
{"pack":{"pack_format":48,"description":"我的任务"}}
```

此文件对应任务 ID `my_story:wood`。安装后执行 `/reload`，新增数据包必要时先用 `/datapack enable "file/my-quests"`。已连接玩家的任务面板会同步刷新，无需修改或重新编译模组。

覆盖内置任务：使用相同路径 `data/traveler_atlas/traveler_atlas/quests/ancient_city.json`。高优先级数据包覆盖低优先级文件。隐藏内置或其他任务：在同路径写入 `{"enabled":false}`。依赖被隐藏任务的后续任务也需要调整或隐藏。

可直接复制 `examples/quest-examples` 文件夹到存档的 `datapacks`，其中提供可运行示例。示例包不会自动安装到玩家世界。

## 完整示例：提交木材

```json
{
  "title": "营地的第一批木材",
  "chapter": "旅途之章 · 第一幕",
  "category": 1,
  "order": 10,
  "icon": "minecraft:oak_log",
  "objective": "提交 8 个原木",
  "description": "收集木材，为营地做好准备。",
  "completed_description": "木材已经备齐。",
  "location": "营地",
  "requires": ["my_story:arrival"],
  "goal": {"type":"item_submit","item":"#minecraft:logs","count":8},
  "rewards": [{"item":"minecraft:emerald","count":2}],
  "experience": 10
}
```

删除 `requires` 可使任务直接接取；保留时需定义对应前置任务。分类：0 主线、1 支线、2 探索、3 委托。`order` 决定同分类排序。

文本字段可直接写中文，也可用 `{"translate":"your.translation.key"}`，后者需要客户端资源包提供对应语言键。内置文案使用语言键，数据包可直接覆盖为文字。`title` 与 `goal` 必填，其余字段可省略。

物品奖励最多 6 项，每项数量 1–64；完成时自动发放一次，背包放不下的物品掉在玩家脚边。`experience` 是经验点数，不是等级。示例古城主线不发放物品。

## 检测类型

接受任务后开始检测。轮询类型每秒检查一次，事件类型随事件累计；各玩家独立存档，未实现团队共享。每个任务目前有一个 `goal`，多阶段流程用 `requires` 串联多个任务。

| `goal.type` | 额外字段 | 判定/提交行为 |
|---|---|---|
| `item_detect` | `item`, `count` | 背包主栏、快捷栏和副手持有指定数量；不消耗。未完成前数量会随库存变化 |
| `item_submit` | `item`, `count` | 点击提交扣物品；可分批累计，只扣剩余所需数量 |
| `xp_detect` | `count` | 当前经验点数达到要求，不消耗 |
| `xp_submit` | `count` | 点击提交扣经验点数，支持分批 |
| `kill` | `entity`, `count` | 接取后玩家造成的实体击杀累计 |
| `block_break` | `block`, `count` | 接取后破坏指定方块累计；取消的事件不计入 |
| `interact_block` | `block`, `count` | 主手右击指定方块；取消的事件不计入。表示交互事件，不保证方块内部操作成功 |
| `advancement` | `advancement` | 已获得完整进度成就，接取前获得的也认可 |
| `stat` | `stat_type`, `stat`, `count` | Minecraft 累计统计达到阈值，包含接取前统计；如 `minecraft:crafted` + `minecraft:crafting_table` |
| `dimension` | `dimension` | 玩家处于指定维度 |
| `biome` | `biome` | 玩家当前群系匹配 |
| `position` | `dimension`, `x`, `y`, `z`, `radius` | 到达坐标半径内，包含高度差；有地图标记和屏幕方向指引 |
| `structure` | `dimension`, `structure`, `radius` | 定位指定结构并进入找到的这一座结构内部；有地下高度导航 |
| `observe_entity` | `entity`, `radius` | 服务端视线命中指定实体，不穿墙；最大 32 格 |
| `observe_block` | `block`, `radius` | 服务端视线命中指定方块；最大 32 格 |
| `fluid_submit` | `fluid`, `count` | 从背包/副手单件容器的 NeoForge 流体能力扣除流体，单位 mB，保留返回的容器 |
| `energy_submit` | `count` | 从背包/副手单件储能物品的 NeoForge 能量能力提取 FE |
| `checkmark` | 无 | 点击确认后完成，适合阅读说明 |
| `custom` | `detector`, `count` | 外部模组检测器或管理员/数据包函数提供进度，见下方 |
| `preview` | 无 | 仅界面占位，不判定、不发奖；可在地图手动绑定目标 |

`item`、`entity`、`block`、`biome`、`fluid` 接受注册 ID 或 `#标签`，支持模组内容。当前物品匹配按 ID/标签，不筛选自定义名称、附魔或其他数据组件。物品检测与提交不遍历箱子、背包模组的嵌套容器或穿戴装备。流体/能量只处理数量为 1 的物品堆，避免堆叠容器复制；不直接从世界中的机器抽取。某些整桶容器不支持不足一桶的部分提取，需提供足够剩余需求。

`dimension` 默认 `minecraft:overworld`；物品、经验、击杀、群系等类型不额外限制维度。`radius` 对位置类型以格为单位（默认 8）；对结构类型是原版结构定位的搜索参数（默认 100，最大 100），不是固定的米数。结构查找只在接取时执行，每位玩家间隔至少 30 秒，复杂世界首次查找可能短暂卡顿。`count` 默认 1，最大 1,000,000。

## 自定义事件 / KubeJS 联动

定义目标：

```json
{"type":"custom","detector":"my_story:talk_to_guide","count":1}
```

任务接取后，服务端剧情逻辑、数据包函数或 KubeJS 可执行：

```mcfunction
travelerquest progress @s my_story:talk_to_guide 1
```

这里第二个参数是**任务 ID**，不要求与 `detector` 相同。命令设置绝对进度，权限等级 2；仅作用于已接取、前置已完成的 `custom` 任务，不能绕过其他类型判定。用服务端来源执行时请使用具体玩家或 `execute as`，不要让所有玩家共享同一个 `@a` 进度。

Java 扩展也可在初始化时注册检测器，每秒服务端调用，返回当前进度：

```java
QuestTasks.registerDetector(ResourceLocation.parse("my_story:talk_to_guide"),
    (player, quest) -> player.getTags().contains("talked_to_guide") ? 1 : 0);
```

未注册的检测器保持现有进度，可以由命令更新。FTB GameStages/FTB XMod Compat 阶段 API 没有硬依赖；需要相应模组后通过此接口桥接。不会读取 FTB Quests 的 SNBT 任务文件，也没有复制其团队系统。

## 重载与存档

- 任务 ID 必须稳定，玩家数据仍存于世界的 `data/traveler_atlas_quests.dat`；0.8.0 的古城坐标与完成状态自动迁移到 `traveler_atlas:ancient_city`。
- 修改标题、描述、奖励不会清除完成状态，也不会重新发奖。
- 修改进行中任务的 `goal` 会重置该任务为未接取，清掉旧目标导航；已经提交的物品不会返还。正式发布前应固定目标，内容变更可使用新 ID。
- 隐藏或暂时移除任务会移除界面与导航，但保留存档记录；相同 ID 恢复后可继续读取。
- 每次加载整批校验：格式、ID、数量、部分注册表引用、缺失前置与依赖循环。无效定义使此次资源重载失败，日志会显示任务 ID；不会悄悄使用默认坐标或默认物品。
- 最多 128 个任务、总 JSON UTF-8 大小 400 KB、单任务最多 16,000 字符。客户端只接收服务器同步的任务定义。

参考 FTB Quests 的任务分类：[官方任务 API 资料](https://github.com/FTBTeam/FTB-Quests/blob/main/_autodocs/api-reference/tasks.md)。此实现使用当前项目的 NeoForge 1.21.1 接口。
