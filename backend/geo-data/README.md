# 行政区划 GeoJSON 数据

由 `scripts/geo/fetch-geo.mjs` 生成，供 `/api/geo/*` 与地图组件使用。

## 当前样例

- `100000.json`：全国省级面（35 个要素）
- `130000.json` / `130000-county.json`：河北省市级 / 县级
- `360000.json` / `360000-county.json`：江西省市级 / 县级
- `regions.json`：3,238 条区划元数据
- `meta.json`：来源、抓取时间与范围

## 重新生成

```bash
# 全国省级 + 河北/江西到县（默认）
node scripts/geo/fetch-geo.mjs --scope sample

# 全国全部省到县（约 30~50MB，按需执行）
node scripts/geo/fetch-geo.mjs --scope all
```

输出目录可用 `--out=` 覆盖；后端通过 `app.geo.dir`（默认 `./geo-data`）读取。

## 数据来源与合规

- 来源：阿里云 DataV GeoAtlas（`https://geo.datav.aliyun.com/areas_v3/bound/`）。
- 用途：POC / 内部系统。该来源未见明确开源许可，**商用交付前必须替换**为天地图或客户提供的有授权数据。
- 对外发布地图需按自然资源部要求标注审图号；请保留 `meta.json` 中的来源与版本信息。
