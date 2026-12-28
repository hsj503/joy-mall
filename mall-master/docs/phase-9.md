# T09 · 商品目录更新与商城演示

[项目首页](../../README.md) · [三分钟演示](../../docs/demo/joymall.mp4) · [分镜与接口](demo-script.md) · [本地启动](../../scripts/README.md)

## 商品目录

[初始化 SQL](../document/sql/mall.sql) 提供 **38 条上架商品、107 条可售 SKU**。手机 16 条，电脑和平板 12 条，音频、穿戴与配件 10 条。[商品图册](../../docs/catalog.md)列出厂商资料与人民币参考价。不同尺寸、充电盒或套装可以单独列项。商品图为原创示意，样例销量从零开始，每条可售 SKU 配置 20 件演示库存。

商品、规格、属性值、品牌数量、分类数量、轮播、首页推荐、适用商品优惠券和原有促销关联一起更新。商城与后台从同一份[本地图片](../../mall-app-web/src/static/catalog)读取 38 张商品图和 3 张轮播图。旧购物车内的两件样例商品标为失效，避免旧选项指向新商品。历史订单仍展示当时的商品快照。

**已有业务库勿重放初始化 SQL。** 本机更新前先做完整备份，在隔离实例还原并演练，再用带数据检查的事务更新原库。演练发现 4 条旧样例 SKU 存在负锁定值，另有 1 条尚有正向锁定。前者随旧目录退出销售，后者保留原 SKU ID 并解除商品关联，供旧订单按 SKU ID 结算或释放。直接统计整张 SKU 表会包含这条历史记录。

在新建的空库导入后，以下查询依次应返回 38、107 和空结果。库存检查适用于初始状态。

```sql
SELECT COUNT(*) FROM pms_product
WHERE publish_status = 1 AND delete_status = 0;

SELECT COUNT(*) FROM pms_sku_stock s
JOIN pms_product p ON p.id = s.product_id
WHERE p.publish_status = 1 AND p.delete_status = 0;

SELECT p.id, p.stock, SUM(s.stock) AS sku_stock
FROM pms_product p LEFT JOIN pms_sku_stock s ON s.product_id = p.id
GROUP BY p.id, p.stock
HAVING COUNT(s.id) = 0 OR p.stock <> SUM(s.stock);
```

## 实机流程

1. 从[首页](../../mall-app-web/src/pages/index/index.vue)打开导购浮窗，进入完整对话页。输入 `iPhone 17e`，查看推荐卡和召回来源。开发模式通过 Vite 的同源代理访问导购公开接口。演示使用模拟话术、MySQL 关键词候选和模拟向量。
2. 在[推荐卡](../../mall-app-web/src/components/ProductCard.vue)点「选规格」，选择浅粉色、256G，确认后在商品详情加购。在购物车将数量从 1 调为 2，再改回 1。去除原详情页固定的浏览量、分享红包和旧服装评价。
3. 通过首页独立秒杀入口参加活动。[秒杀页](../../mall-app-web/src/pages/seckill/index.vue)在排队中和待支付时同步查询会员订单与库存。自动轮询最长 30 秒，退出页面停止，之后可手动刷新。
4. 在独立演示库使用 SKU `3001`、模拟活动价 3999 元、库存 3 件和 10 秒队列 TTL。下单后剩余 2 件，未支付订单自动关闭，剩余库存回到 3 件。刷新后仍显示订单已关闭，同一会员不能重新抢购。新空库需自行创建并上架活动。

[视频](../../docs/demo/joymall.mp4)为 H5 实机操作录屏，配有分段文字讲解和点击提示，延长了部分页面停留时间。画面中的时间间隔不用于性能评估。[动图](../../docs/demo/preview.gif)按导购、加购与秒杀并列展示关键帧。系统架构、智能导购、秒杀订单的 SVG 与可编辑 draw.io 源文件都在[图示目录](../../docs/diagrams/)。

## 验证记录

| 检查范围 | 结果 |
| --- | --- |
| 数据迁移 | 备份还原演练和原库更新均通过 27 项事务检查。订单、订单明细、退货申请、秒杀活动、秒杀订单、会员和 AI 日志七张表迁移前后校验和相同 |
| 数据一致性 | 38 个商品详情逐一验证。两个本机商品索引与原库逐项核对商品 ID、名称、货号、价格、库存和图片地址 |
| 前端 | 两端构建和类型检查通过。两端各 41 项目录图片与源文件逐一校验。秒杀页状态测试 5 项通过 |
| 启动与媒体 | [启动器](../../scripts/dev.ps1)管理的六个应用均监听本机回环地址。视频按 H.264 全片解码，1600 × 900，12 fps，2160 帧 |
| 历史性能 | 通过 [T07.1](phase-7.1.md) 和 [T08](phase-8.md) 存档离线复核。本阶段没有重跑压测，旧报告中的 SKU、索引规模和结果仍对应当时的测试数据 |

从仓库根目录复核前端与历史实验。两端需要已安装锁文件中的依赖。C 端的 `vue-tsc` 已对齐后台的 3.2.1，解决旧版本在 TypeScript 5.9 下启动失败的问题。

```powershell
Push-Location mall-app-web
node --experimental-strip-types --test tests/seckill.test.mjs
npm run tsc
npx vite build --emptyOutDir false
Pop-Location

Push-Location mall-admin-web
npx vue-tsc --build
npx vite build --emptyOutDir false
Pop-Location

Push-Location mall-master
node docs/perf/node/compare.mjs docs/perf/raw/t071-before docs/perf/raw/t071-final
node docs/perf/t08/verify.mjs
Pop-Location
```

开发服务的本地日志位于 `logs/dev/`。账号、登录令牌、数据库备份和资料采集工具均不随演示发布。
