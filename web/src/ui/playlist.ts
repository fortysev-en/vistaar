import { Catalog } from '../catalog'
import { Custom } from '../custom'
import { h, icon } from '../dom'
import { focusFirst } from '../nav/focus'
import { Store } from '../store'
import { App, type Screen } from './app'
import { keyboard } from './keyboard'

/** Custom Playlist M3U: a name and the viewer's own link, typed with the keyboard. The old playlist is kept if the new one fails. Port of PlaylistActivity. */
export function playlistScreen(): Screen {
  let name = Custom.name === 'My Playlist' ? '' : Custom.name
  let url = Store.customPlaylistUrl
  let active: 'name' | 'url' = 'url'
  let busy = false
  const nameText = h('div', { style: { font: '26px sans-serif' } })
  const urlText = h('div', { style: { font: '22px "Roboto Mono",Consolas,monospace', wordBreak: 'break-all', maxHeight: '70px', overflow: 'hidden' } })
  const status = h('div', { style: { fontSize: '20px', color: 'var(--muted)', marginTop: '14px', minHeight: '28px' } })
  const say = (m: string, bad: boolean) => { status.textContent = m; status.style.color = bad ? 'var(--amber)' : 'var(--muted)' }
  const paint = () => {
    nameText.textContent = name || 'My Playlist'; nameText.style.color = name ? 'var(--text)' : 'var(--dim)'
    urlText.textContent = url || 'https://'; urlText.style.color = url ? 'var(--text)' : 'var(--dim)'
    nameBox.classList.toggle('on', active === 'name'); urlBox.classList.toggle('on', active === 'url')
    remove.style.display = Store.customPlaylistUrl ? '' : 'none'
  }

  async function apply(link: string, playlistName: string) {
    if (busy) return
    if (!/^https?:\/\//.test(link)) { say('The link must start with http:// or https://', true); return }
    const renameOnly = link === Store.customPlaylistUrl && Custom.channels.length > 0
    busy = true; say(renameOnly ? 'Renaming…' : 'Loading playlist…', false)
    const err = await Custom.switchTo(link, playlistName || 'My Playlist')
    busy = false
    if (err) say(err + '. The previous playlist is still in use.', true)
    else { say(renameOnly ? 'Renamed to ' + Custom.name + '.' : 'Loaded ' + Custom.channels.length + ' channels under ' + Custom.name + '.', false); paint(); Catalog.start(false) }
  }

  const kb = keyboard((k) => {
    const set = (v: string) => { if (active === 'name') name = v; else url = v }
    const cur = active === 'name' ? name : url
    if (k === 'del') set(cur.slice(0, -1)); else if (k === 'clear') set(''); else if (k === 'https://') { active = 'url'; url = 'https://' } else if (cur.length < 300) set(cur + k)
    paint()
  }, true, true)
  const use = h('div', { class: 'bigbtn go', f: true, style: { flex: '1' }, onclick: () => apply(url.trim(), name.trim()) }, 'Use this link')
  const remove = h('div', { class: 'bigbtn', f: true, style: { flex: '1', marginLeft: '16px', display: Store.customPlaylistUrl ? '' : 'none' },
    onclick: () => { if (busy) return; Custom.clear(); name = ''; url = ''; paint(); say('Removed. My Playlist is empty now.', false) } }, 'Remove saved playlist')
  const nameBox = h('div', { class: 'qbox', f: true, style: { height: '72px', padding: '0 24px' }, onclick: () => { active = 'name'; paint() } }, nameText)
  const urlBox = h('div', { class: 'qbox', f: true, style: { height: '88px', display: 'block', padding: '12px 24px', overflow: 'hidden' }, onclick: () => { active = 'url'; paint() } }, urlText)
  // Fields, buttons and the keyboard side by side, not stacked -- the keyboard alone is taller than the
  // screen, so a single column always needed a scrollbar.
  const el = h('div', { class: 'screen' },
    h('div', { class: 'backp', f: true, onclick: () => App.go('settings') }, icon('left', 20), 'Settings'),
    h('div', { style: { position: 'absolute', left: '96px', top: '150px', width: '820px' } },
      h('div', { style: { fontSize: '48px', fontWeight: '600' } }, 'Custom Playlist M3U'),
      h('div', { style: { fontSize: '22px', color: 'var(--muted)', margin: '8px 0 20px' } }, 'A name and your own M3U link. The name becomes its tab.'),
      h('div', { style: { marginBottom: '12px' } }, nameBox),
      urlBox,
      h('div', { style: { display: 'flex', marginTop: '28px' } }, use, remove), status),
    h('div', { style: { position: 'absolute', left: '960px', top: '150px', width: '860px' } }, kb))
  paint()
  return { el, mount() { focusFirst('.kb .key') }, onBack() { App.go('settings'); return true }, onKey(a) { if (a.type === 'char') { if (active === 'name') name += a.ch; else url += a.ch; paint(); return true } return false } }
}
