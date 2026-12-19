# Mega Stacks

1スタックの最大数を変更する（初期値1280）。64個の物を基準に比例し、16個の物は常にその1/4、1個の物は1個のまま。/megastacks <数> で変更（OP）。ホストと全員に必要。

| Minecraft | バージョン | ソース |
|---|---|---|
| 1.7.10 | 1.0.2 | `1.7.10/` |
| 1.10.2 | 1.0.2 | `1.10.2/` |
| 1.12.2 | 1.0.4 | `1.12.2/` |

- modid: `megastacks`
- 配布jarのファイル名は常に `megastacks.jar`（Prismで同じMODとして上書きされるよう固定）。バージョンは `mcmod.info` で管理しています。
- 完成したjarは [Releases](../../releases) にあります。タグは `<Minecraftバージョン>-v<MODバージョン>`（例: `1.12.2-v1.0.4`）。

## フォルダ構成

```
<Minecraftバージョン>/
  src/main/java/       … Javaソース
  src/main/resources/  … mcmod.info・テクスチャ・モデル・言語ファイルなど
```

## ビルドについて

現在は Minecraft / Forge から作ったコンパイル用の部品を使って手元でビルドしています。これらは配布できないため、このリポジトリには含めていません。
ソースは Forge の通常のフォルダ構成（`src/main/java`・`src/main/resources`）に合わせてあるので、ForgeGradle のプロジェクトに入れてビルドすることもできます。

全MODの一覧は [dl47s-mods](https://github.com/DoLonaAnd/dl47s-mods) を見てください。

## ライセンス

MIT License
