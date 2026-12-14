import { Catalog } from '../catalog'
import { Custom } from '../custom'
import { h, icon } from '../dom'
import { focusFirst } from '../nav/focus'
import { Store } from '../store'
import { App, type Screen } from './app'
import { keyboard } from './keyboard'

/** Custom Playlist M3U: the viewer's own link, typed with the keyboard. The old link is kept if the new one fails. Port of PlaylistActivity. */
export function playlistScreen(): Screen {
  let url = Store.customPlaylistUrl
  let busy = false
  const urlText = h('div', { style: { font: '26px "Roboto Mono",Consolas,monospace', wordBreak: 'break-all', maxHeight: '80px', overflow: 'hidden' } })
  const status = h('div', { style: { fontSize: '20px', color: 'var(--muted)', marginTop: '14px', minHeight: '28px' } })
  const say = (m: string, bad: boolean) => { status.textContent = m; status.style.color = bad ? 'var(--amber)' : 'var(--muted)' }
  const paint = () => {
    urlText.textContent = url || 'https://'; urlText.style.color = url ? 'var(--text)' : 'var(--dim)'
    remove.style.display = Store.customPlaylistUrl ? '' : 'none'
  }

  async function apply(link: string) {
    if (busy) return
    if (!/^https?:\/\//.test(link)) { say('The link must start with http:// or https://', true); return }
    busy = true; say('Loading playlist…', false)
    const err = await Custom.switchTo(link)
    busy = false
    if (err) say(err + '. The previous playlist is still in use.', true); else { say('Loaded ' + Custom.channels.length + ' channels under My Playlist.', false); paint(); Catalog.start(false) }
  }

  const kb = keyboard((k) => {
    if (k === 'del') url = url.slice(0, -1); else if (k === 'clear') url = ''; else if (k === 'https://') url = 'https://'; else if (url.length < 300) url += k
    paint()
  }, true, true)
  const use = h('div', { class: 'bigbtn go', f: true, style: { flex: '1' }, onclick: () => apply(url.trim()) }, 'Use this link')
  const remove = h('div', { class: 'bigbtn', f: true, style: { flex: '1', marginLeft: '16px', display: Store.customPlaylistUrl ? '' : 'none' },
    onclick: () => { if (busy) return; Custom.clear(); url = ''; paint(); say('Removed. My Playlist is empty now.', false) } }, 'Remove saved playlist')
  const el = h('div', { class: 'screen' },
    h('div', { class: 'backp', f: true, onclick: () => App.go('settings') }, icon('left', 20), 'Settings'),
    h('div', { style: { position: 'absolute', left: '96px', top: '150px', width: '1000px' } },
      h('div', { style: { fontSize: '48px', fontWeight: '600' } }, 'Custom Playlist M3U'),
      h('div', { style: { fontSize: '22px', color: 'var(--muted)', margin: '8px 0 20px' } }, 'Your own M3U link. It shows under the My Playlist tab.'),
      h('div', { class: 'qbox', style: { height: '104px', display: 'block', padding: '14px 24px', overflow: 'hidden' } }, urlText),
      h('div', { style: { marginTop: '12px' } }, kb), h('div', { style: { display: 'flex', marginTop: '20px' } }, use, remove), status))
  paint()
  return { el, mount() { focusFirst('.kb .key') }, onBack() { App.go('settings'); return true }, onKey(a) { if (a.type === 'char') { url += a.ch; paint(); return true } return false } }
}
