function rank({ source, ids }, relevant) {
  if (source === 'error') return '请求失败'
  if (source === 'keyword_search') return '热门兜底 ' + ids.join(' ')
  return ids.map(id => relevant.includes(id) ? '**' + id + '**' : id).join(' ') || '空'
}

// Run after compare(), which checks query and row ordering.
export function cases(sets, before, after) {
  const lines = [
    '# T15 · 商品排名对照', '',
    '[结果解读](../../phase-15.md) · [保留题标注](holdout.json) · [回归题标注](../t14/queries.json) · [两次采集](../raw/t15/)', '',
    '商品 ID 按返回顺序排列，粗体为命中的相关项。每题最多列出 10 件，热门兜底只记展示。', '',
  ]
  for (const [key, label] of [['holdout', '保留题'], ['regression', '回归题']]) {
    lines.push('## ' + label, '', '| 题号 | 问题 | 相关 ID | 修复前 | 修复后 |', '| --- | --- | --- | --- | --- |')
    for (const [i, { id, query, relevant }] of sets[key].entries()) {
      const cells = [id, query, relevant.join(' ') || '无',
        ...[before, after].map(run => rank(run.batches[key].rows[i], relevant))]
      lines.push('| ' + cells.map(cell => cell.replaceAll('|', '&#124;')).join(' | ') + ' |')
    }
    lines.push('')
  }
  return lines.join('\n')
}

export function chart({ environment, holdout: { before, after } }) {
  const n = after.overall.count, m = after.negatives.count
  const measures = [
    ['相关商品进入前十的比例', r => r.overall.recallAt10, v => (v * 100).toFixed(2) + '%'],
    ['第一件商品符合要求', r => r.overall.top1, v => Math.round(v * n) + ' / ' + n],
    ['没有匹配时正确返回空列表', r => r.negatives.rejectionRate, v => Math.round(v * m) + ' / ' + m],
  ]
  const panels = measures.map(([label, value, format], i) => {
    const bars = [before, after].map((r, j) => {
      const v = value(r)
      return `    <g transform="translate(0,${j * 48})">
      <rect width="198" height="14" rx="7" fill="#e8ebf3"/>
      <rect width="${(198 * v).toFixed(2)}" height="14" rx="7" fill="${j ? '#4f46ce' : '#8795ae'}"/>
      <text x="298" y="14" text-anchor="end" fill="${j ? '#4035ba' : '#465572'}">${format(v)}</text>
    </g>`
    }).join('\n')
    return `  <g transform="translate(${36 + i * 346},148)">
    <text y="-35">${label}</text>
${bars}
  </g>`
  }).join('\n')
  return `<svg xmlns="http://www.w3.org/2000/svg" width="1060" height="248" viewBox="0 0 1060 248" role="img" aria-labelledby="title desc">
  <title id="title">商品检索 · 修复前后对比</title>
  <desc id="desc">仅统计保留题。每组上方为修复前，下方为修复后，条长按百分比显示。</desc>
  <rect width="1060" height="248" rx="20" fill="#f8f9fd"/>
  <g font-family="Segoe UI, Microsoft YaHei, sans-serif" font-weight="600" font-size="20" fill="#1b2840">
  <text x="36" y="49" font-size="26">独立保留题</text>
  <text x="207" y="48" font-size="17" font-weight="400" fill="#52637b">${environment.products} 件商品　 /　${n} 道有匹配的题　 /　${m} 道无匹配的题</text>
  <circle cx="822" cy="41" r="7" fill="#8795ae"/><text x="838" y="48" font-size="18">修复前</text>
  <circle cx="948" cy="41" r="7" fill="#4f46ce"/><text x="964" y="48" font-size="18">修复后</text>
  <path d="M36 72H1026 M358 96V216 M704 96V216" stroke="#dce2ee"/>
${panels}
  </g>
</svg>\n`
}
