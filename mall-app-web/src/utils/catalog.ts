import type { CategoryTreeNode } from '@/types/product'

// 分类树的父级数量可能为零，先看子级。老接口缺少数量时保留入口。
export function storefrontGroups(tree: CategoryTreeNode[]) {
  const weight = (node: CategoryTreeNode) => node.productCount ?? 0
  return tree
    .filter((group) => group.showStatus !== 0)
    .map((group) => {
      const children = (group.children || [])
        .filter((child) => child.showStatus !== 0 && child.productCount !== 0)
        .sort((a, b) => weight(b) - weight(a))
      const total = children.reduce((sum, child) => sum + weight(child), 0)
      return { ...group, children, total }
    })
    .filter((group) => group.children.length > 0)
    .sort((a, b) => b.total - a.total)
}
