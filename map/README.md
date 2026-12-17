# Football Park 游戏地图

`football_park` 是随 MineFootball 提供的一张足球公园地图，同一个世界内包含 4 个不同规格的球场；主球场按 5v5（10 名玩家同时活动）的规模设计，可直接配合插件默认配置使用。

![地图俯视预览](football_park_preview.png)

## 文件

| 路径 | 说明 |
| --- | --- |
| `football_park/` | Nukkit-MOT / 基岩版 LevelDB 世界目录，放到服务端 `worlds/` 下即可 |
| `football_park.mcworld` | 同一地图的 Bedrock 世界压缩包，可用于客户端导入预览 |
| `football_park_preview.png` | 地图俯视预览图 |

## 球场一览

所有球场地面高度均为 `Y=64`（脚踩方块顶面），球门开口中心位于各自球门线上，球门尺寸统一为 `7×3` 以匹配插件球门实体模型。每个球场四周都建有高 7 格、厚 2 格的围墙（石砖墙基 + 白色墙面 + 队伍色腰带 + 石砖压顶），墙体在球门处留出 `7×5` 的开口，球（包括手打模式的大球）会在围墙和球场边界上反弹。

| 球场 ID | 名称 | 中心坐标 (x, y, z) | 长轴 | 长 × 宽 | 表面风格 |
| --- | --- | --- | --- | --- | --- |
| `main` | 主球场 | 0.5, 64.0, 0.5 | X | 160 × 104 | 草地 + 白线 |
| `park` | 公园球场 | 158.5, 64.0, 0.5 | Z | 120 × 76 | 草地 + 白线 |
| `training` | 训练球场 | 0.5, 64.0, 126.5 | X | 100 × 60 | 青色 + 浅蓝条纹场地 |
| `court` | 街角球场 | 158.5, 64.0, 126.5 | Z | 80 × 48 | 橙色赤陶场地 |

球场参数已写入 `src/main/resources/config.yml`（插件默认配置）：

- `world`: `football_park`
- 两个球门沿长轴分布在中心点两侧；未配置 `goals` 时按中心点和 `length` 自动计算，正好落在场地两端的球门线上。
- 开球站位未显式配置，由插件按队伍人数在球场中心附近自动生成。

## 地图内容

- 4 个带完整标线的球场：边线、中线、中圈、罚球区、球门区和罚球点。
- 每个球场四周有高 7 格、厚 2 格的高围墙，围墙上沿长边两侧与看台配色呼应（红/蓝腰带），四角为石砖压顶；球门处留有 `7×5` 开口以兼容踢球模式与手打模式。
- 每个球场两侧有红/蓝看台（长边中央留有 5 格宽通道）、围挡和四角泛光灯，连接道路可通向球场。
- 十字景观大道、连通各球场的步道、道路两侧的路灯、中央广场与足球雕塑、树木、花丛和外围绿篱。
- 世界时间固定为正午，关闭昼夜循环、天气循环和自然刷怪（`doDaylightCycle=false`、`doWeatherCycle=false`、`doMobSpawning=false`、`keepInventory=true`），适合作为比赛场地。

## 安装

1. 将 `map/football_park/` 整个目录复制到服务端 `worlds/` 下（目录名保持 `football_park`）。
2. 安装/更新 MineFootball 插件。新安装时插件会自动生成默认 `plugins/MineFootball/config.yml`，其中已包含 4 个球场。
3. 如果服务端已有旧的 `plugins/MineFootball/config.yml`，把其中的 `arenas` 部分替换为 `src/main/resources/config.yml` 里的内容，或直接删除旧配置后重启服务器让插件重新生成。
4. 启动服务器后可用 `/football arenas` 查看全部球场，用 `/football join <球场ID> <red|blue>` 加入比赛。

> 世界出生点位于中央广场北侧 `(90.5, 64, 61.5)`。若只需在客户端查看地图，可导入 `football_park.mcworld`；在 Nukkit 服务端中请使用解压后的 `football_park/` 目录。
