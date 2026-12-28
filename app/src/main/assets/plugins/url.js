// Part of TagTunes. SPDX-License-Identifier: GPL-3.0-or-later
//
// The environment plugins run in, 2 of 4: URL and URLSearchParams, for the addresses plugins take
// apart and put together. Hosts aren't converted (no punycode); whether an address may be asked is
// decided by the app, never here.
(function (internal) {
    'use strict';

    const PORTS = { 'http:': '80', 'https:': '443', 'ws:': '80', 'wss:': '443', 'ftp:': '21' };

    // Percent-encodes what mustn't stand in a part of a URL, and leaves what is encoded already.
    function encode(text, unsafe) {
        return text.replace(unsafe, (char) => {
            try {
                return encodeURIComponent(char).replace(/'/g, '%27');
            } catch (e) {
                return '%EF%BF%BD';
            }
        });
    }
    const PATH = /[\u0000-\u0020"#<>?`{}\u007f]|[\ud800-\udbff][\udc00-\udfff]|[^\u0000-\u007f]/g;
    const QUERY = /[\u0000-\u0020"#<>'\u007f]|[\ud800-\udbff][\udc00-\udfff]|[^\u0000-\u007f]/g;
    const HASH = /[\u0000-\u0020"<>`\u007f]|[\ud800-\udbff][\udc00-\udfff]|[^\u0000-\u007f]/g;

    function decodeForm(text) {
        text = text.replace(/\+/g, ' ');
        try {
            return decodeURIComponent(text);
        } catch (e) {
            // Not UTF-8 throughout: decode what is.
            return text.replace(/(%[0-9a-f]{2})+/gi, (part) => {
                try { return decodeURIComponent(part); } catch (e) { return part; }
            });
        }
    }
    function encodeForm(text) {
        return encodeURIComponent(text.replace(/[\ud800-\udbff](?![\udc00-\udfff])|(?<![\ud800-\udbff])[\udc00-\udfff]/g, '\ufffd'))
            .replace(/[!'()~]/g, (char) => '%' + char.charCodeAt(0).toString(16).toUpperCase())
            .replace(/%20/g, '+');
    }

    class URLSearchParams {
        #list = [];
        #changed = null;

        constructor(init) {
            if (init === undefined || init === null) return;
            if (typeof init === 'object' || typeof init === 'function') {
                const pairs = typeof init[Symbol.iterator] === 'function' ? init : Object.entries(init);
                for (const [name, value] of pairs) this.#list.push([String(name), String(value)]);
            } else {
                this.#list = URLSearchParams.#parse(String(init));
            }
        }
        static #parse(text) {
            return text.replace(/^\?/, '').split('&').filter(Boolean).map((pair) => {
                const at = pair.indexOf('=');
                return at < 0 ? [decodeForm(pair), ''] : [decodeForm(pair.slice(0, at)), decodeForm(pair.slice(at + 1))];
            });
        }
        // Ties the parameters of a URL to it.
        static _of(text, changed) {
            const params = new URLSearchParams(text);
            params.#changed = changed;
            return params;
        }
        _reset(text) { this.#list = URLSearchParams.#parse(text); }
        #change() { if (this.#changed) this.#changed(this.toString()); }

        get size() { return this.#list.length; }
        append(name, value) { this.#list.push([String(name), String(value)]); this.#change(); }
        delete(name) { this.#list = this.#list.filter((pair) => pair[0] !== String(name)); this.#change(); }
        get(name) { const pair = this.#list.find((it) => it[0] === String(name)); return pair ? pair[1] : null; }
        getAll(name) { return this.#list.filter((it) => it[0] === String(name)).map((it) => it[1]); }
        has(name) { return this.#list.some((it) => it[0] === String(name)); }
        set(name, value) {
            const at = this.#list.findIndex((it) => it[0] === String(name));
            if (at < 0) {
                this.#list.push([String(name), String(value)]);
            } else {
                this.#list[at][1] = String(value);
                this.#list = this.#list.filter((it, i) => i <= at || it[0] !== String(name));
            }
            this.#change();
        }
        sort() { this.#list.sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0)); this.#change(); }
        forEach(run, that) { for (const [name, value] of this.#list) run.call(that, value, name, this); }
        * entries() { for (const pair of this.#list) yield [pair[0], pair[1]]; }
        * keys() { for (const pair of this.#list) yield pair[0]; }
        * values() { for (const pair of this.#list) yield pair[1]; }
        [Symbol.iterator]() { return this.entries(); }
        toString() { return this.#list.map((it) => encodeForm(it[0]) + '=' + encodeForm(it[1])).join('&'); }
        get [Symbol.toStringTag]() { return 'URLSearchParams'; }
    }

    function removeDots(path) {
        const parts = path.split('/').slice(1);
        const kept = [];
        parts.forEach((part, i) => {
            const dots = part.replace(/%2e/gi, '.');
            if (dots === '..') kept.pop();
            else if (dots !== '.') { kept.push(part); return; }
            if (i === parts.length - 1) kept.push('');
        });
        return '/' + kept.join('/');
    }

    class URL {
        #protocol; #username = ''; #password = ''; #hostname = ''; #port = ''; #path = ''; #search = ''; #hash = '';
        #params = null;

        constructor(url, base) {
            const text = String(url).trim().replace(/[\t\n\r]/g, '');
            const from = base === undefined ? null : new URL(base);
            const scheme = /^([a-z][a-z0-9+.-]*):/i.exec(text);
            if (!scheme && !from) throw new TypeError('Invalid URL: ' + text);
            this.#protocol = scheme ? scheme[1].toLowerCase() + ':' : from.protocol;
            let rest = scheme ? text.slice(scheme[0].length) : text;
            const special = this.#protocol in PORTS;
            const hash = rest.indexOf('#');
            if (hash >= 0) { this.hash = rest.slice(hash); rest = rest.slice(0, hash); }
            const query = rest.indexOf('?');
            const hasQuery = query >= 0;
            if (hasQuery) { this.#search = URL.#query(rest.slice(query + 1)); rest = rest.slice(0, query); }
            if (special) rest = rest.replace(/\\/g, '/');

            if (/^\/\//.test(rest) || (scheme && special)) {
                rest = rest.replace(special ? /^\/*/ : /^\/\//, '');
                const end = rest.indexOf('/');
                this.#authority(end < 0 ? rest : rest.slice(0, end), special);
                this.#path = encode(end < 0 ? '' : rest.slice(end), PATH);
            } else if (scheme) {
                this.#path = encode(rest, PATH);
                return;
            } else {
                this.#username = from.username; this.#password = from.password;
                this.#hostname = from.hostname; this.#port = from.port;
                if (rest === '') {
                    this.#path = from.pathname;
                    if (!hasQuery) this.#search = from.search;
                } else {
                    this.#path = encode(rest[0] === '/' ? rest : from.pathname.replace(/[^/]*$/, '') + rest, PATH);
                }
            }
            if (this.#path !== '' || special) this.#path = removeDots(this.#path || '/');
        }

        static #query(text) { return text === '' ? '' : '?' + encode(text, QUERY); }
        #authority(text, special) {
            const at = text.lastIndexOf('@');
            if (at >= 0) {
                const user = text.slice(0, at);
                const colon = user.indexOf(':');
                this.#username = encodeURIComponent(decodeForm(colon < 0 ? user : user.slice(0, colon)));
                this.#password = colon < 0 ? '' : encodeURIComponent(decodeForm(user.slice(colon + 1)));
            }
            this.host = text.slice(at + 1);
            if (special && !this.#hostname) throw new TypeError('Invalid URL: no host');
        }

        get protocol() { return this.#protocol; }
        set protocol(value) { this.#protocol = String(value).replace(/:.*$/, '').toLowerCase() + ':'; }
        get username() { return this.#username; }
        set username(value) { this.#username = encodeURIComponent(value); }
        get password() { return this.#password; }
        set password(value) { this.#password = encodeURIComponent(value); }
        get host() { return this.#hostname + (this.#port ? ':' + this.#port : ''); }
        set host(value) {
            const parts = /^(\[[^\]]*\]|[^:]*)(?::(\d*))?$/.exec(String(value));
            if (!parts || /[\s#%/<>?@\\^|]/.test(parts[1])) throw new TypeError('Invalid URL: bad host');
            this.#hostname = parts[1].toLowerCase();
            if (parts[2] !== undefined) this.port = parts[2];
        }
        get hostname() { return this.#hostname; }
        set hostname(value) { this.host = String(value).replace(/:\d*$/, ''); }
        get port() { return this.#port; }
        set port(value) {
            const port = String(value);
            if (port !== '' && !(Number(port) <= 65535)) throw new TypeError('Invalid URL: bad port');
            this.#port = port === '' ? '' : String(Number(port));
            if (PORTS[this.#protocol] === this.#port) this.#port = '';
        }
        get pathname() { return this.#path; }
        set pathname(value) { this.#path = removeDots(encode(String(value).replace(/^\/?/, '/'), PATH)); }
        get search() { return this.#search; }
        set search(value) {
            this.#search = URL.#query(String(value).replace(/^\?/, ''));
            if (this.#params) this.#params._reset(this.#search);
        }
        get searchParams() {
            if (!this.#params) this.#params = URLSearchParams._of(this.#search, (text) => { this.#search = text && '?' + text; });
            return this.#params;
        }
        get hash() { return this.#hash; }
        set hash(value) {
            const text = String(value).replace(/^#/, '');
            this.#hash = text === '' ? '' : '#' + encode(text, HASH);
        }
        get origin() { return this.#protocol in PORTS ? this.#protocol + '//' + this.host : 'null'; }
        get href() {
            const user = this.#username || this.#password
                ? this.#username + (this.#password ? ':' + this.#password : '') + '@' : '';
            const slashes = this.#hostname || this.#protocol in PORTS || this.#protocol === 'file:' ? '//' : '';
            return this.#protocol + slashes + user + this.host + this.#path + this.#search + this.#hash;
        }
        set href(value) {
            const url = new URL(value);
            this.#protocol = url.protocol; this.#username = url.username; this.#password = url.password;
            this.#hostname = url.hostname; this.#port = url.port; this.#path = url.pathname;
            this.search = url.search; this.#hash = url.hash;
        }
        toString() { return this.href; }
        toJSON() { return this.href; }
        static canParse(url, base) {
            try { return Boolean(new URL(url, base)); } catch (e) { return false; }
        }
        get [Symbol.toStringTag]() { return 'URL'; }
    }

    internal.define('URL', URL);
    internal.define('URLSearchParams', URLSearchParams);
})(internal);
