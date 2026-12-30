import { ViewPlugin, Decoration, EditorView, ViewUpdate, WidgetType } from '@codemirror/view'
import type { SyntaxNode } from '@lezer/common'
import { syntaxTree } from '@codemirror/language'
import { ContextWidget, ImageWidget } from './widgets'

export const markdownPlugin = ViewPlugin.fromClass(
  class {
    decorations

    constructor(view: EditorView) {
      this.decorations = this.buildDeco(view)
    }

    update(update: ViewUpdate) {
      if (
        update.docChanged ||
        update.viewportChanged ||
        update.selectionSet ||
        syntaxTree(update.startState) !== syntaxTree(update.state)
      ) {
        this.decorations = this.buildDeco(update.view)
      }
    }

    buildDeco(view: EditorView) {
      const decos: { from: number; to: number; deco: Decoration }[] = []
      const selectionRanges = view.state.selection.ranges
      const isCursorInMatch = (start: number, end: number) => {
        return selectionRanges.some(
          (r: { from: number; to: number }) => r.from <= end && r.to >= start
        )
      }

      const linkRanges: { from: number; to: number }[] = []

      for (const { from, to } of view.visibleRanges) {
        const text = view.state.doc.sliceString(from, to)
        let match

        // Image / Audio Embeds (![alt](path))
        const reImage = /!\[(.*?)\]\((.*?)\)/g
        while ((match = reImage.exec(text)) !== null) {
          const start = from + match.index
          const end = start + match[0].length
          linkRanges.push({ from: start, to: end })

          const altText = match[1]!
          const assetPath = match[2]!.trim()

          if (!isCursorInMatch(start, end)) {
            decos.push({
              from: start,
              to: end,
              deco: Decoration.replace({
                widget: new ImageWidget(assetPath, altText),
              }),
            })
          }
        }

        // ==Highlight==
        const reHighlight = /==(.*?)==/g
        while ((match = reHighlight.exec(text)) !== null) {
          const start = from + match.index
          const end = start + match[0].length
          if (start + 2 <= end - 2) {
            if (!isCursorInMatch(start, end)) {
              decos.push({ from: start, to: start + 2, deco: Decoration.replace({}) })
              decos.push({ from: end - 2, to: end, deco: Decoration.replace({}) })
            }
            decos.push({
              from: start + 2,
              to: end - 2,
              deco: Decoration.mark({ class: 'cm-custom-highlight' }),
            })
          }
        }

        // Lists
        const reList = /^(\s*)\*\s+/gm
        while ((match = reList.exec(text)) !== null) {
          const start = from + match.index + match[1]!.length
          const end = start + 1
          if (!isCursorInMatch(start, end + 1)) {
            decos.push({ from: start, to: end, deco: Decoration.replace({}) })
          }
        }

        // Links
        const reLink = /\[(.*?)\]\((.*?)\)/g
        while ((match = reLink.exec(text)) !== null) {
          const start = from + match.index
          if (start > 0 && view.state.doc.sliceString(start - 1, start) === '!') {
            continue
          }
          const end = start + match[0].length
          linkRanges.push({ from: start, to: end })

          const textStart = start + 1
          const textEnd = start + 1 + match[1]!.length
          const urlStart = textEnd
          const urlEnd = end

          let isFile = false
          let linkPath = match[2]!.trim()

          if (linkPath.startsWith('/file')) {
            isFile = true
            linkPath = linkPath.substring(5).trim().replace(/\\/g, '/')
          } else if (linkPath.startsWith('/url')) {
            linkPath = linkPath.substring(4).trim()
          }

          if (!isCursorInMatch(start, end)) {
            decos.push({ from: start, to: textStart, deco: Decoration.replace({}) })
            decos.push({ from: urlStart, to: urlEnd, deco: Decoration.replace({}) })
          }

          if (isFile) {
            decos.push({
              from: textStart,
              to: textEnd,
              deco: Decoration.mark({
                class: 'cm-custom-file-link',
                attributes: { 'data-path': linkPath, title: 'Open file: ' + linkPath },
              }),
            })
          } else {
            decos.push({
              from: textStart,
              to: textEnd,
              deco: Decoration.mark({
                class: 'cm-custom-clickable-link',
                attributes: { 'data-url': linkPath, title: linkPath },
              }),
            })
          }
        }

        // Context Command (/ctx, /context)
        const reCtx = /^\/(ctx|context)\b/gm
        while ((match = reCtx.exec(text)) !== null) {
          const start = from + match.index
          const end = start + match[0].length
          if (!isCursorInMatch(start, end)) {
            decos.push({
              from: start,
              to: end,
              deco: Decoration.replace({ widget: new ContextWidget() }),
            })
          } else {
            decos.push({
              from: start,
              to: end,
              deco: Decoration.mark({ class: 'cm-ctx-highlight' }),
            })
          }
        }
      }

      // Traverse AST for Markdown syntax
      syntaxTree(view.state).iterate({
        enter: (node: SyntaxNode) => {
          if (node.type.name.startsWith('ATXHeading')) {
            const marker = node.node.firstChild
            if (marker?.name === 'HeaderMark' && marker.from === node.from) {
              const suffix = view.state.sliceDoc(marker.to, node.to)
              const spacing = /^[ \t]+/.exec(suffix)?.[0].length ?? 0
              const end = marker.to + spacing
              // Do not decorate line breaks or hide the only visible text on a blank heading.
              if (suffix.trim() && !isCursorInMatch(marker.from, end)) {
                decos.push({ from: marker.from, to: end, deco: Decoration.replace({}) })
              }
            }
          }

          if (node.type.name === 'EmphasisMark' || node.type.name === 'StrongMark') {
            const parent = node.node.parent
            if (parent) {
              const start = parent.from
              const end = parent.to
              if (!isCursorInMatch(start, end)) {
                decos.push({ from: node.from, to: node.to, deco: Decoration.replace({}) })
              }
            }
          }

          if (node.type.name === 'HorizontalRule') {
            const start = node.from
            const end = node.to
            if (!isCursorInMatch(start, end)) {
              decos.push({
                from: start,
                to: end,
                deco: Decoration.replace({
                  widget: new (class extends WidgetType {
                    eq() {
                      return true
                    }
                    toDOM() {
                      const hr = document.createElement('hr')
                      hr.className = 'cm-hr'
                      return hr
                    }
                  })(),
                }),
              })
            }
          }
        },
      })

      try {
        const ranges = decos.map((d) => d.deco.range(d.from, d.to))
        return Decoration.set(ranges, true)
      } catch (e) {
        // eslint-disable-next-line no-console
        console.error('markdownPlugin error:', e)
        return Decoration.none
      }
    }
  },
  { decorations: (v) => v.decorations }
)
