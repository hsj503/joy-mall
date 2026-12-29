import { test } from 'node:test'
import assert from 'node:assert/strict'
import { storefrontGroups } from '../src/utils/catalog.ts'

test('空目录及隐藏分类不出现在商城入口中', () => {
  const groups = storefrontGroups([
    { id: 1, showStatus: 0, children: [{ id: 10, productCount: 5 }] },
    { id: 2, children: [{ id: 20, showStatus: 0, productCount: 6 }] },
    { id: 3, children: [{ id: 30, productCount: 0 }] },
    { id: 4, children: null },
  ])
  assert.deepEqual(groups, [])
})

test('按可见子分类的商品数量排序，保留未返回数量的分类，不改写原始树', () => {
  const tree = [
    { id: 1, children: [{ id: 10 }, { id: 11, productCount: 100, showStatus: 0 }] },
    {
      id: 2,
      productCount: 0,
      children: [
        { id: 21, productCount: 1 },
        { id: 22, productCount: 3 },
      ],
    },
    {
      id: 3,
      children: [
        { id: 31, productCount: 2 },
        { id: 32, productCount: 0 },
      ],
    },
  ]
  const original = structuredClone(tree)
  const groups = storefrontGroups(tree)
  assert.deepEqual(
    groups.map((g) => g.id),
    [2, 3, 1],
  )
  assert.deepEqual(
    groups.map((g) => g.children.map((c) => c.id)),
    [[22, 21], [31], [10]],
  )
  assert.deepEqual(tree, original)
})
