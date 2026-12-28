// Part of TagTunes. SPDX-License-Identifier: GPL-3.0-or-later
//
// The environment plugins run in, 1 of 4: what a script expects of its global scope besides the
// language itself. The four files share the object `internal`, which the last one takes away again.
globalThis.internal = (function (global) {
    'use strict';

    // host(name, ...strings): the only way out of the engine, see ScriptRunner.kt.
    const host = global.__host;
    // Taken now, as a plugin can replace them. The app checks what it's sent all the same.
    const { parse, stringify } = JSON;
    const internal = { global: global, host: host, parse: parse, stringify: stringify };

    function define(name, value) {
        Object.defineProperty(global, name, { value: value, writable: true, configurable: true, enumerable: false });
    }
    internal.define = define;

    define('window', global);
    define('self', global);
    define('navigator', { product: 'ReactNative', userAgent: '' });

    // --- console

    function show(value) {
        if (typeof value === 'string') return value;
        if (value instanceof Error) return value.name + ': ' + value.message;
        try {
            const text = JSON.stringify(value);
            return text === undefined ? String(value) : text;
        } catch (e) {
            return Object.prototype.toString.call(value);
        }
    }
    internal.show = show;

    const console = {};
    for (const level of ['log', 'info', 'warn', 'error', 'debug', 'trace']) {
        console[level] = function () {
            host('log', level, Array.prototype.map.call(arguments, show).join(' '));
        };
    }
    for (const name of ['time', 'timeEnd', 'group', 'groupEnd', 'table', 'dir', 'assert']) console[name] = function () {};
    define('console', console);

    // --- Timers

    const timers = new Map();
    let lastTimer = 0;

    function addTimer(run, delay, repeat, args) {
        if (typeof run !== 'function') throw new TypeError('A timer needs a function');
        const id = ++lastTimer;
        const ms = Math.max(repeat ? 4 : 0, Math.floor(Number(delay)) || 0);
        timers.set(id, { run: run, args: args, repeat: repeat ? ms : -1 });
        startTimer(id, ms);
        return id;
    }
    function startTimer(id, ms) {
        const refused = host('timer', String(id), String(ms));
        if (refused) {
            timers.delete(id);
            throw new Error(refused);
        }
    }
    function clearTimer(id) {
        timers.delete(Number(id));
    }
    internal.fireTimer = function (id) {
        const timer = timers.get(id);
        if (!timer) return;
        if (timer.repeat >= 0) startTimer(id, timer.repeat);
        else timers.delete(id);
        timer.run.apply(global, timer.args);
    };

    define('setTimeout', function (run, delay, ...args) { return addTimer(run, delay, false, args); });
    define('setInterval', function (run, delay, ...args) { return addTimer(run, delay, true, args); });
    define('setImmediate', function (run, ...args) { return addTimer(run, 0, false, args); });
    define('requestAnimationFrame', function (run) { return addTimer(() => run(Date.now() - started), 16, false, []); });
    for (const name of ['clearTimeout', 'clearInterval', 'clearImmediate', 'cancelAnimationFrame']) define(name, clearTimer);
    define('queueMicrotask', function (run) { Promise.resolve().then(run); });

    const started = Date.now();
    define('performance', { timeOrigin: started, now: () => Date.now() - started });

    // --- Bytes and text

    const ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
    const DIGITS = new Uint8Array(128).fill(255);
    for (let i = 0; i < 64; i++) DIGITS[ALPHABET.charCodeAt(i)] = i;
    DIGITS[45] = 62; // The URL-safe alphabet: - and _
    DIGITS[95] = 63;

    function toBase64(bytes) {
        if (bytes.toBase64) return bytes.toBase64();
        const parts = [];
        for (let i = 0; i < bytes.length; i += 3) {
            const n = (bytes[i] << 16) | ((bytes[i + 1] || 0) << 8) | (bytes[i + 2] || 0);
            parts.push(
                ALPHABET[n >> 18] + ALPHABET[(n >> 12) & 63] +
                (i + 1 < bytes.length ? ALPHABET[(n >> 6) & 63] : '=') +
                (i + 2 < bytes.length ? ALPHABET[n & 63] : '='));
        }
        return parts.join('');
    }

    // Takes both alphabets, and skips what belongs to neither, as Node does.
    function fromBase64(text) {
        const bytes = new Uint8Array(Math.floor(text.length * 3 / 4) + 3);
        let length = 0, bits = 0, held = 0;
        for (let i = 0; i < text.length; i++) {
            const code = text.charCodeAt(i);
            if (code === 61) break;
            const digit = code < 128 ? DIGITS[code] : 255;
            if (digit === 255) continue;
            bits = ((bits << 6) | digit) & 0xffffff;
            held += 6;
            if (held >= 8) {
                held -= 8;
                bytes[length++] = (bits >> held) & 255;
            }
        }
        return bytes.slice(0, length);
    }

    function encodeUtf8(text) {
        const bytes = new Uint8Array(text.length * 3);
        let length = 0;
        for (let i = 0; i < text.length; i++) {
            let code = text.charCodeAt(i);
            if (code >= 0xd800 && code < 0xe000) {
                const low = code < 0xdc00 ? text.charCodeAt(i + 1) : 0;
                if (low >= 0xdc00 && low < 0xe000) {
                    code = 0x10000 + ((code - 0xd800) << 10) + (low - 0xdc00);
                    i++;
                } else {
                    code = 0xfffd;
                }
            }
            if (code < 0x80) {
                bytes[length++] = code;
            } else if (code < 0x800) {
                bytes[length++] = 0xc0 | (code >> 6);
                bytes[length++] = 0x80 | (code & 63);
            } else if (code < 0x10000) {
                bytes[length++] = 0xe0 | (code >> 12);
                bytes[length++] = 0x80 | ((code >> 6) & 63);
                bytes[length++] = 0x80 | (code & 63);
            } else {
                bytes[length++] = 0xf0 | (code >> 18);
                bytes[length++] = 0x80 | ((code >> 12) & 63);
                bytes[length++] = 0x80 | ((code >> 6) & 63);
                bytes[length++] = 0x80 | (code & 63);
            }
        }
        return bytes.slice(0, length);
    }

    function decodeText(bytes, encoding) {
        const text = host('decode', encoding, toBase64(bytes));
        if (text === null || text === undefined) throw new RangeError('Unknown encoding: ' + encoding);
        return text;
    }

    function latin1(bytes) {
        const parts = [];
        for (let i = 0; i < bytes.length; i += 4096) {
            parts.push(String.fromCharCode.apply(null, bytes.subarray(i, i + 4096)));
        }
        return parts.join('');
    }
    function fromLatin1(text) {
        const bytes = new Uint8Array(text.length);
        for (let i = 0; i < text.length; i++) bytes[i] = text.charCodeAt(i);
        return bytes;
    }

    function bytesOf(data) {
        if (data instanceof Uint8Array) return data;
        if (data instanceof ArrayBuffer) return new Uint8Array(data);
        if (ArrayBuffer.isView(data)) return new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
        return null;
    }
    Object.assign(internal, { toBase64, fromBase64, encodeUtf8, decodeText, bytesOf });

    define('btoa', function (text) {
        text = String(text);
        for (let i = 0; i < text.length; i++) {
            if (text.charCodeAt(i) > 255) throw new RangeError('btoa takes characters up to U+00FF only');
        }
        return toBase64(fromLatin1(text));
    });
    define('atob', function (text) { return latin1(fromBase64(String(text))); });

    define('TextEncoder', class TextEncoder {
        get encoding() { return 'utf-8'; }
        encode(text) { return encodeUtf8(text === undefined ? '' : String(text)); }
    });
    define('TextDecoder', class TextDecoder {
        constructor(encoding) { this.encoding = String(encoding || 'utf-8').toLowerCase(); }
        decode(data) {
            if (data === undefined) return '';
            const text = decodeText(bytesOf(data), this.encoding);
            return text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;
        }
    });

    // The part of Node's Buffer that plugins use to change encodings.
    class Buffer extends Uint8Array {
        static from(data, encoding) {
            let bytes;
            if (typeof data === 'string') {
                switch (String(encoding || 'utf8').toLowerCase()) {
                    case 'base64': case 'base64url': bytes = fromBase64(data); break;
                    case 'hex':
                        bytes = new Uint8Array(data.length >> 1);
                        for (let i = 0; i < bytes.length; i++) bytes[i] = parseInt(data.substr(i * 2, 2), 16);
                        break;
                    case 'latin1': case 'binary': case 'ascii': bytes = fromLatin1(data); break;
                    default: bytes = encodeUtf8(data);
                }
            } else {
                bytes = bytesOf(data) || Uint8Array.from(data && data.type === 'Buffer' ? data.data : data);
            }
            const buffer = new Buffer(bytes.length);
            buffer.set(bytes);
            return buffer;
        }
        static alloc(size, fill) {
            const buffer = new Buffer(size);
            return fill === undefined ? buffer : buffer.fill(typeof fill === 'string' ? fill.charCodeAt(0) : fill);
        }
        static allocUnsafe(size) { return new Buffer(size); }
        static isBuffer(value) { return value instanceof Buffer; }
        static byteLength(data, encoding) { return Buffer.from(data, encoding).length; }
        static concat(list, length) {
            const total = length === undefined ? list.reduce((sum, item) => sum + item.length, 0) : length;
            const buffer = new Buffer(total);
            let at = 0;
            for (const item of list) {
                const part = item.subarray(0, Math.max(0, total - at));
                buffer.set(part, at);
                at += part.length;
            }
            return buffer;
        }
        toString(encoding, start, end) {
            const bytes = this.subarray(start || 0, end === undefined ? this.length : end);
            switch (String(encoding || 'utf8').toLowerCase()) {
                case 'base64': return toBase64(bytes);
                case 'base64url': return toBase64(bytes).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
                case 'hex': return Array.prototype.map.call(bytes, (b) => (b < 16 ? '0' : '') + b.toString(16)).join('');
                case 'latin1': case 'binary': case 'ascii': return latin1(bytes);
                case 'utf16le': case 'ucs2': return decodeText(bytes, 'utf-16le');
                default: return decodeText(bytes, 'utf-8');
            }
        }
        toJSON() { return { type: 'Buffer', data: Array.from(this) }; }
        equals(other) { return this.length === other.length && this.every((b, i) => b === other[i]); }
    }
    define('Buffer', Buffer);

    define('crypto', {
        getRandomValues(array) {
            const bytes = bytesOf(array);
            bytes.set(fromBase64(host('random', String(bytes.length))));
            return array;
        },
    });

    define('structuredClone', function (value) {
        const seen = new Map();
        return (function clone(item) {
            if (typeof item === 'function' || typeof item === 'symbol') throw new TypeError('It cannot be cloned');
            if (item === null || typeof item !== 'object') return item;
            if (seen.has(item)) return seen.get(item);
            let copy;
            if (item instanceof Date) return new Date(item.getTime());
            if (item instanceof RegExp) return new RegExp(item.source, item.flags);
            if (item instanceof ArrayBuffer) return item.slice(0);
            if (ArrayBuffer.isView(item)) return item.slice();
            if (item instanceof Map) {
                seen.set(item, copy = new Map());
                item.forEach((v, k) => copy.set(clone(k), clone(v)));
            } else if (item instanceof Set) {
                seen.set(item, copy = new Set());
                item.forEach((v) => copy.add(clone(v)));
            } else {
                seen.set(item, copy = Array.isArray(item) ? new Array(item.length) : {});
                for (const key of Object.keys(item)) copy[key] = clone(item[key]);
            }
            return copy;
        })(value);
    });

    return internal;
})(globalThis);
