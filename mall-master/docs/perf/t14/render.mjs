// Render from the archived samples only. No requests or external fonts.
export function chart({ es, standard, hybrid }) {
  const routes = [
    ['ES 简单搜索', es, '#7890a7'],
    ['ES 综合搜索', standard, '#197887'],
    ['混合检索', hybrid, '#6743cc'],
  ]
  const bars = routes.map(([label, result, color], i) => {
    const values = [result.overall.recallAt10, result.overall.top1, result.negatives.rejectionRate]
    const cells = values.map((value, j) =>
      `<g transform="translate(${192 + j * 288},0)">
        <rect y="-7" width="176" height="14" rx="7" fill="#e7ecf4"/>
        <rect y="-7" width="${(176 * value).toFixed(2)}" height="14" rx="7" fill="${color}"/>
        <text text-anchor="end" x="255" y="6">${Number((100 * value).toFixed(2))}%</text>
      </g>`).join('\n    ')
    return `<g transform="translate(0,${144 + 52 * i})">
    <text x="36" y="6" fill="${color}">${label}</text>
    ${cells}
  </g>`
  }).join('\n  ')
  return `<svg xmlns="http://www.w3.org/2000/svg" width="1060" height="307" viewBox="0 0 1060 307" role="img" aria-labelledby="title desc">
  <title id="title">JoyMall 商品检索实测</title>
  <desc id="desc">同一批合成问题下，对比两种 ES 搜索与本机混合检索的商品召回、第一位命中和正确返回空列表的比例。</desc>
  <rect width="1060" height="307" rx="18" fill="#f8f9fd"/>
  <g font-family="Segoe UI, Microsoft YaHei, sans-serif" font-weight="600" font-size="18" fill="#182539">
  <text x="36" y="45" font-size="25">商品检索实测</text>
  <text x="1023" y="44" text-anchor="end" font-size="16" font-weight="400" fill="#4a556d">38 件演示商品　 /　50 道有匹配的题　 /　10 道无匹配的题</text>
  <path d="M36 68H1023 M36 170H1023 M36 222H1023" stroke="#dde3ee"/>
  <text x="36" y="105">检索方式</text>
  <text x="192" y="105">Recall@10</text>
  <text x="480" y="105">首位命中率</text>
  <text x="768" y="105">正确返回空列表的比例</text>
  ${bars}
  <text x="36" y="286" font-size="15" font-weight="400" fill="#4a556d">前两列只统计有匹配的题，末列只统计无匹配的题。条形长度均按 0 到 100% 绘制。</text>
  </g>
</svg>\n`
}

export function cases(queries, batches) {
  const byRoute = Object.fromEntries(batches.map(b => [b.route, b.rows]))
  const headings = { model: '型号', category: '品类、价格与规格', scenario: '场景与功能', negative: '应当返回空列表' }
  const out = [
    '# T14 逐题核对', '',
    '[结果解读](../../phase-14.md) · [标注依据](queries.json) · [原始排名](../raw/t14/)', '',
    '数字为商品 ID，按实际返回顺序排列，相关商品以粗体标出。空列表显示为「空」。热门兜底只记录展示内容，不计召回。', '',
  ]
  const list = (ids, relevant) => ids.map(id => relevant.includes(id) ? '**' + id + '**' : id).join(' ') || '空'
  for (const [group, title] of Object.entries(headings)) {
    out.push('## ' + title, '', '| 题号 | 问题 | 相关 ID | ES 简单 | ES 综合 | 混合检索 |',
      '| --- | --- | --- | --- | --- | --- |')
    for (const [i, q] of queries.entries()) {
      if (group !== q.group) continue
      const cells = ['es', 'standard', 'hybrid'].map(route => {
        const row = byRoute[route][i]
        if (row.source === 'error') return '请求失败'
        if (row.source === 'keyword_search') return '热门兜底 ' + list(row.ids, [])
        return list(row.ids, q.relevant)
      })
      out.push('| ' + [q.id, q.query.replaceAll('|', '&#124;'), list(q.relevant, []), ...cells].join(' | ') + ' |')
    }
    out.push('')
  }
  return out.join('\n')
}
