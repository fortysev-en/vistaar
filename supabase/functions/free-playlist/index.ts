// Merges the admin's enabled playlist URLs (stored in free_playlists, unreadable by the
// client's anon key) into one M3U and serves that. Deploy with --no-verify-jwt: it's a
// public read-only resource, not per-user data.
import { createClient } from 'npm:@supabase/supabase-js@2'

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, OPTIONS',
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { headers: CORS })

  const supabase = createClient(Deno.env.get('SUPABASE_URL')!, Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!)
  const { data, error } = await supabase.from('free_playlists').select('url').eq('enabled', true).order('sort_order')

  let merged = '#EXTM3U\n'
  if (!error && data?.length) {
    const texts = await Promise.all(
      data.map(async (row) => {
        try {
          const r = await fetch(row.url)
          return r.ok ? await r.text() : ''
        } catch {
          return ''
        }
      })
    )
    for (const t of texts) {
      const body = t.replace(/^\s*#EXTM3U[^\n]*\n/, '')
      if (body.trim()) merged += body.trimEnd() + '\n'
    }
  }

  return new Response(merged, {
    headers: { ...CORS, 'Content-Type': 'audio/x-mpegurl', 'Cache-Control': 'public, max-age=600' },
  })
})
