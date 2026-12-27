import { describe, expect, it } from 'vitest'
import { Catalog } from '../src/catalog'
import { Custom } from '../src/custom'
import { Free } from '../src/free'
import type { Channel } from '../src/types'

const ch = (id: string, name: string, extra: Partial<Channel> = {}): Channel =>
  ({ id, name, order: 0, lang: 1, hd: false, logo: '', url: '', ua: '', ref: '', cat: 0, premium: false, ...extra })
const free = (id: string, name: string) => ch(id, name, { url: 'https://x/' + id + '.m3u8' })
const custom = (id: string, name: string) => ch(id, name, { url: 'https://y/' + id + '.m3u8' })

describe('twinOf (free channel to the same channel on the Jio plan)', () => {
  it('matches names across spacing, "(India)" and HD', () => {
    Catalog.all = [ch('1132', 'Star Plus HD', { premium: true }), ch('931', 'Star Bharat HD')]
    Catalog.playable = new Set(['1132', '931'])
    Free.channels = [free('fa', 'StarPlus (India) HD'), free('fb', 'Star Bharat (India) HD'), free('fc', 'Sony Sports Ten 3 Hindi'), free('fd', '&TV')]
    expect(Catalog.twinOf('fa')).toBe('1132')
    expect(Catalog.twinOf('fb')).toBe('931')
    expect(Catalog.twinOf('fc')).toBeNull()
    expect(Catalog.twinOf('fd')).toBeNull()
  })
  it('ignores Jio channels the plan does not include, and picks up new ones', () => {
    Catalog.all = [ch('1132', 'Star Plus HD')]
    Catalog.playable = new Set()
    Free.channels = [free('fa', 'StarPlus (India) HD')]
    expect(Catalog.twinOf('fa')).toBeNull()
    Catalog.playable.add('1132')
    expect(Catalog.twinOf('fa')).toBe('1132')
  })
})

describe('free vs. custom playlist channels (id prefix keeps the two pools apart)', () => {
  it('allFor routes a free id to Free.shown and a custom id to Custom.shown', () => {
    Free.channels = [free('fa', 'A')]
    Custom.channels = [custom('ca', 'B')]
    expect(Catalog.allFor(free('fa', 'A'))).toBe(Free.shown)
    expect(Catalog.allFor(custom('ca', 'B'))).toBe(Custom.shown)
  })
  it('recents resolves a custom id from Custom.shown, not Free.shown', () => {
    Free.channels = [free('fa', 'A')]
    Custom.channels = [custom('ca', 'B')]
    Catalog.recentIds = () => ['ca']
    expect(Catalog.recents().map((c) => c.id)).toEqual(['ca'])
  })
})

describe('favourites', () => {
  it('drops a favourite once its playlist empties and no longer has it', () => {
    Catalog.clearFavs()
    Catalog.all = []; Catalog.playable = new Set()
    Free.channels = [free('fa', 'A')]; Free.loading = false
    Custom.channels = []; Custom.loading = false
    Catalog.toggleFav('fa')
    expect(Catalog.favourites().map((c) => c.id)).toEqual(['fa'])
    Free.channels = [] // the admin emptied Free TV (or Custom.clear() ran)
    expect(Catalog.favourites()).toEqual([])
    expect(Catalog.isFav('fa')).toBe(false) // the dead favourite itself is forgotten, not just hidden
  })
  it('never lists the same channel twice, even if two pools return the same id', () => {
    Catalog.clearFavs()
    Catalog.all = []; Catalog.playable = new Set()
    Free.channels = [free('fa', 'A')]; Free.loading = false
    Custom.channels = [custom('fa', 'A')]; Custom.loading = false // contrived: same id surfaces from both pools
    Catalog.toggleFav('fa')
    expect(Catalog.favourites().map((c) => c.id)).toEqual(['fa'])
  })
})
