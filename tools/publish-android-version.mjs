#!/usr/bin/env node
// Publishes only the version feed. Upload the signed APK separately before publishing.
import { createHash } from 'node:crypto'
import { constants } from 'node:fs'
import { lstat, open } from 'node:fs/promises'
import { homedir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import { parseArgs } from 'node:util'

const endpoint = 'https://console.hsocial.app/api/admin/portal/static-asset?path=android/latest.json'
const defaultUrl = 'https://github.com/honestTai/hsocial-android/releases/latest'
const maxBytes = 256 * 1024 * 1024
const string = { type: 'string' }, flag = { type: 'boolean' }
const options = {
  version: string, build: string, 'min-build': string, notes: string, 'notes-file': string,
  'download-url': string, apk: string, sha256: string, size: string, 'force-update': flag, 'dry-run': flag,
}

// Never forward raw parser, filesystem, HTTP or JSON errors to the console.
class PublishError extends Error {}
function check(condition, message) {
  if (!condition) throw new PublishError(message)
}

function positiveInt(raw, name, max = 2147483647) {
  check(/^[1-9][0-9]*$/.test(raw) && Number(raw) <= max, `${name} 必须是 1 到 ${max} 之间的整数`)
  return Number(raw)
}

function validVersion(version) {
  const match = /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-([a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)*))?(?:\+[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)*)?$/.exec(version)
  return match && !match[4]?.split('.').some(id => /^0\d+$/.test(id))
}

function validateUrl(raw) {
  const hosts = ['hsocial.app', 'dl.hsocial.app', 'github.com']
  const match = /^https:\/\/([a-z0-9.-]+)(?::([0-9]+))?(?:[/?#]|$)/i.exec(raw)
  check(match && hosts.includes(match[1].toLowerCase()) && (!match[2] || Number(match[2]) > 0) &&
    !/[\s\\<>"{}|^`\x00-\x1f\x7f]/.test(raw) && !/%(?![0-9A-Fa-f]{2})/.test(raw) && URL.canParse(raw),
  '下载地址必须使用受信任域名的 HTTPS 链接，且不能包含用户信息')
}

async function readSafe(path, limit, consume, secret = false) {
  const file = resolve(path)
  for (let dir = dirname(file); dirname(dir) !== dir; dir = dirname(dir)) {
    check(!(await lstat(dir)).isSymbolicLink(), '文件路径不能包含符号链接')
  }
  const before = await lstat(file, { bigint: true })
  check(before.isFile(), '只允许读取普通文件，禁止符号链接')
  const handle = await open(file, constants.O_RDONLY | (constants.O_NOFOLLOW ?? 0) | (constants.O_NONBLOCK ?? 0))
  try {
    const stat = await handle.stat({ bigint: true })
    check(stat.isFile() && stat.dev === before.dev && stat.ino === before.ino, '读取时文件已被替换')
    if (secret && process.platform !== 'win32') {
      check((stat.mode & 0o7777n) === 0o600n, '~/.hsocial/portal-admin.json 权限必须为 0600')
    }
    check(stat.size <= limit, '文件过大')
    const result = await consume(handle, Number(stat.size))
    const after = await handle.stat({ bigint: true })
    check(after.size === stat.size && after.mtimeNs === stat.mtimeNs, '读取时文件已发生变化')
    return result
  } finally {
    await handle.close()
  }
}

async function apkMetadata(path) {
  return readSafe(path, maxBytes, async (handle, size) => {
    const header = Buffer.alloc(4)
    await handle.read(header, 0, 4, 0)
    check(header.equals(Buffer.from([0x50, 0x4b, 3, 4])), 'APK 文件头不正确')
    const hash = createHash('sha256')
    let bytes = 0
    for await (const chunk of handle.createReadStream({ start: 0, end: size - 1, autoClose: false })) {
      hash.update(chunk)
      bytes += chunk.length
    }
    check(bytes === size, 'APK 读取不完整')
    return { sha256: hash.digest('hex'), size }
  })
}

async function buildFeed(args) {
  const version = args.version
  check(validVersion(version), '请用 --version 指定 SemVer 版本，例如 1.0.1')
  const build = positiveInt(args.build, '--build')
  const minBuild = args['min-build'] === undefined ? undefined : positiveInt(args['min-build'], '--min-build', build)
  let sha256 = args.sha256?.trim().toLowerCase()
  check(sha256 === undefined || /^[0-9a-f]{64}$/.test(sha256), '--sha256 必须是 64 位十六进制值')
  check(args.apk !== undefined || sha256 !== undefined, '必须提供 --apk 或有效的 --sha256')
  const downloadUrl = args['download-url'] ?? defaultUrl
  validateUrl(downloadUrl)
  check(args.notes === undefined || args['notes-file'] === undefined, '--notes 与 --notes-file 只能使用一个')
  const notes = args['notes-file'] === undefined ? args.notes :
    await readSafe(args['notes-file'], 512 * 1024, handle => handle.readFile('utf8'))
  let size = args.size === undefined ? undefined : positiveInt(args.size, '--size', maxBytes)
  if (args.apk !== undefined) {
    const apk = await apkMetadata(args.apk)
    check(sha256 === undefined || sha256 === apk.sha256, 'APK 与指定的 SHA-256 不符')
    check(size === undefined || size === apk.size, 'APK 与指定的大小不符')
    sha256 = apk.sha256
    size = apk.size
  }
  const feed = { version, build, minBuild, forceUpdate: args['force-update'] ?? false, notes: notes?.trim(),
    downloadUrl, channel: 'android', publishedAt: new Date().toISOString(), sha256, size }
  check(Buffer.byteLength(JSON.stringify(feed)) <= 1048576, '更新信息超过客户端读取上限')
  return feed
}

async function publish(feed) {
  const cfg = await readSafe(join(homedir(), '.hsocial', 'portal-admin.json'), 65536,
    async handle => JSON.parse(await handle.readFile('utf8')), true)
  const key = cfg.adminKey ?? cfg.adminApiKey ?? cfg.apiKey ?? cfg.token
  check(typeof key === 'string' && key.trim(), '管理员配置缺少 adminKey')
  const headers = { 'Content-Type': 'application/json', Authorization: `Bearer ${key.trim()}` }
  const id = cfg.cfAccessClientId ?? process.env.CF_ACCESS_CLIENT_ID
  const secret = cfg.cfAccessClientSecret ?? process.env.CF_ACCESS_CLIENT_SECRET
  if (id || secret) {
    check(typeof id === 'string' && id.trim() && typeof secret === 'string' && secret.trim(), 'Cloudflare Access 配置不完整')
    headers['CF-Access-Client-Id'] = id.trim()
    headers['CF-Access-Client-Secret'] = secret.trim()
  }
  const response = await fetch(endpoint, { method: 'PUT', headers, body: JSON.stringify(feed),
    redirect: 'error', signal: AbortSignal.timeout(30000) })
  check(response.ok && (await response.json().catch(() => null))?.ok === true, `发布失败（HTTP ${response.status}）`)
  console.log(`已发布 android/latest.json 版本 ${feed.version} (${feed.build})`)
}

try {
  const { values } = parseArgs({ options })
  const feed = await buildFeed(values)
  if (values['dry-run']) {
    // Signed URL parameters are not part of the preview. No credentials are read in dry-run mode.
    console.log(JSON.stringify({ ...feed, downloadUrl: feed.downloadUrl.split(/[?#]/, 1)[0] }, null, 2))
  } else {
    await publish(feed)
  }
} catch (error) {
  console.error(error instanceof PublishError ? error.message : '操作失败，请检查参数、文件权限、管理员配置或网络连接')
  process.exitCode = 1
}
