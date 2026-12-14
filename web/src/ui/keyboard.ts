import { h, icon } from '../dom'

const SYMBOLS = ':/.-_?=&%~!@#$^*()+[]{}|;\'"<>,'

/** On-screen keyboard (letters, digits, optional URL symbols) that works with any remote. [onKey] gets a character, 'del', 'clear' or 'space'.
 * [withShift] adds a real Shift/Caps key that emits the uppercase letter while held on -- off by default so callers that already manage their
 * own case (like rename.ts's smart capitalisation) see no change. */
export function keyboard(onKey: (k: string) => void, symbols = false, withShift = false): HTMLElement {
  const kb = h('div', { class: 'kb' })
  let caps = false
  const add = (label: string, k: string, cls = '') => kb.appendChild(h('div', { class: 'key ' + cls, f: true, onclick: () => onKey(k) }, label === '⌫' ? icon('backspace', 30) : label))
  'abcdefghijklmnopqrstuvwxyz0123456789'.split('').forEach((c) => {
    kb.appendChild(h('div', { class: 'key', f: true, onclick: () => onKey(caps ? c.toUpperCase() : c) }, c.toUpperCase()))
  })
  if (symbols) SYMBOLS.split('').forEach((c) => add(c, c))
  if (withShift) {
    const shiftKey = h('div', { class: 'key sm', f: true }, 'Shift')
    shiftKey.addEventListener('click', () => { caps = !caps; shiftKey.classList.toggle('on', caps) })
    kb.appendChild(shiftKey)
  }
  if (symbols) { add('⌫', 'del', 'sm'); add('Clear', 'clear', 'sm'); add('https://', 'https://', 'sm'); kb.classList.add('tight') } // links have no spaces; keys are shorter so the whole screen fits
  else { add('Space', ' ', 'sm w2'); add('⌫', 'del', 'sm'); add('Clear', 'clear', 'sm') }
  return kb
}
