// Part of TagTunes. SPDX-License-Identifier: GPL-3.0-or-later
//
// The environment plugins run in, 3 of 4: requests. The app makes them (PluginNetwork.kt), and
// refuses, limits and records them there. This gives them the shapes plugins know: axios, as far as
// plugins use it, and fetch. Written for TagTunes; no code of axios is in it.
(function (internal) {
    'use strict';

    const { host, parse, stringify, define, toBase64, fromBase64, encodeUtf8, bytesOf } = internal;

    // --- To the app and back

    const waiting = new Map();
    let lastRequest = 0;

    // Asks the app; `request` is what PluginNetwork.kt reads. `aborted` gets a function that gives up.
    function send(request, aborted) {
        return new Promise((resolve, reject) => {
            const id = ++lastRequest;
            const refused = host('request', String(id), 'http', stringify(request));
            if (refused) {
                reject(Object.assign(new Error(refused), { code: 'ERR_NETWORK' }));
                return;
            }
            waiting.set(id, { resolve, reject });
            if (aborted) {
                aborted((error) => {
                    if (!waiting.delete(id)) return;
                    host('abort', String(id));
                    reject(error);
                });
            }
        });
    }
    // `head` is JSON: an error's code and message, or all of the answer but its body.
    internal.reply = function (id, head, body) {
        const request = waiting.get(id);
        if (!request) return;
        waiting.delete(id);
        const answer = parse(head);
        if (answer.code) request.reject(Object.assign(new Error(answer.message), { code: answer.code }));
        else request.resolve(Object.assign(answer, { body }));
    };

    // --- AbortController

    class AbortSignal {
        constructor() { this.aborted = false; this.reason = undefined; this.onabort = null; this._listeners = new Set(); }
        addEventListener(type, run) { if (type === 'abort') this._listeners.add(run); }
        removeEventListener(type, run) { this._listeners.delete(run); }
        throwIfAborted() { if (this.aborted) throw this.reason; }
        static timeout(ms) {
            const controller = new AbortController();
            setTimeout(() => controller.abort(Object.assign(new Error('The time is up'), { name: 'TimeoutError' })), ms);
            return controller.signal;
        }
    }
    class AbortController {
        constructor() { this.signal = new AbortSignal(); }
        abort(reason) {
            const signal = this.signal;
            if (signal.aborted) return;
            signal.aborted = true;
            signal.reason = reason === undefined
                ? Object.assign(new Error('The operation was aborted'), { name: 'AbortError' }) : reason;
            const event = { type: 'abort', target: signal };
            if (typeof signal.onabort === 'function') signal.onabort(event);
            for (const run of Array.from(signal._listeners)) run.call(signal, event);
        }
    }
    define('AbortSignal', AbortSignal);
    define('AbortController', AbortController);

    // Calls `run` once `signal` is aborted, or at once if it is.
    function whenAborted(signal, run) {
        if (signal.aborted) run(signal.reason);
        else signal.addEventListener('abort', () => run(signal.reason));
    }

    // --- axios

    class AxiosError extends Error {
        constructor(message, code, config, request, response) {
            super(message);
            this.name = 'AxiosError';
            this.isAxiosError = true;
            if (code) this.code = code;
            if (config) this.config = config;
            if (request) this.request = request;
            if (response) { this.response = response; this.status = response.status; }
        }
        toJSON() { return { name: this.name, message: this.message, code: this.code, status: this.status }; }
    }
    class CanceledError extends AxiosError {
        constructor(message, config) {
            super(message || 'canceled', 'ERR_CANCELED', config);
            this.name = 'CanceledError';
            this.__CANCEL__ = true;
        }
    }

    // Headers under their names whatever the case; an object that also reads like a plain one.
    class AxiosHeaders {
        constructor(from) { if (from) this.set(from); }
        _name(name) {
            const lower = String(name).toLowerCase();
            return Object.keys(this).find((key) => key.toLowerCase() === lower);
        }
        set(name, value) {
            if (name && typeof name === 'object') {
                for (const key of Object.keys(name)) this.set(key, name[key]);
            } else if (name) {
                const old = this._name(name);
                if (old !== undefined && old !== name) delete this[old];
                if (value === undefined || value === null || value === false) delete this[name];
                else this[name] = Array.isArray(value) ? value.map(String) : String(value);
            }
            return this;
        }
        get(name) { const key = this._name(name); return key === undefined ? undefined : this[key]; }
        has(name) { return this._name(name) !== undefined; }
        delete(name) { const key = this._name(name); if (key !== undefined) delete this[key]; return key !== undefined; }
        toJSON() { return Object.assign({}, this); }
        static from(value) { return value instanceof AxiosHeaders ? value : new AxiosHeaders(value); }
    }
    for (const name of Object.getOwnPropertyNames(AxiosHeaders.prototype)) {
        Object.defineProperty(AxiosHeaders.prototype, name, { enumerable: false });
    }

    const isPlain = (value) => {
        if (value === null || typeof value !== 'object') return false;
        const prototype = Object.getPrototypeOf(value);
        return prototype === null || prototype === Object.prototype;
    };

    // a=1&b[]=2&b[]=3&c[d]=4, with the characters axios leaves readable.
    function serializeParams(params, serializer) {
        const serialize = typeof serializer === 'function' ? serializer : serializer && serializer.serialize;
        if (serialize) return serialize(params, serializer);
        if (params instanceof URLSearchParams) return params.toString();
        const encode = (text) => encodeURIComponent(text)
            .replace(/%3A/gi, ':').replace(/%24/g, '$').replace(/%2C/gi, ',').replace(/%20/g, '+')
            .replace(/%5B/gi, '[').replace(/%5D/gi, ']');
        const parts = [];
        (function add(value, name) {
            if (value === undefined || (value === null && name === '')) return;
            if (value instanceof Date) value = value.toISOString();
            if (Array.isArray(value)) {
                value.forEach((item, i) => add(item, name + (item !== null && typeof item === 'object' ? '[' + i + ']' : '[]')));
            } else if (value !== null && typeof value === 'object') {
                for (const key of Object.keys(value)) add(value[key], name === '' ? key : name + '[' + key + ']');
            } else if (value !== null) {
                parts.push(encode(name) + '=' + encode(String(value)));
            }
        })(params, '');
        return parts.join('&');
    }

    function buildUrl(config) {
        let url = String(config.url || '');
        if (config.baseURL && !/^([a-z][a-z\d+\-.]*:)?\/\//i.test(url)) {
            url = url ? String(config.baseURL).replace(/\/+$/, '') + '/' + url.replace(/^\/+/, '') : String(config.baseURL);
        }
        if (config.params) {
            const text = serializeParams(config.params, config.paramsSerializer);
            if (text) url = url.replace(/#.*$/, '') + (url.includes('?') ? '&' : '?') + text;
        }
        return url;
    }

    function merge(base, over) {
        const merged = Object.assign({}, base);
        for (const key of Object.keys(over || {})) {
            if (over[key] === undefined || key === 'headers') continue;
            merged[key] = isPlain(merged[key]) && isPlain(over[key]) && key !== 'data'
                ? merge(merged[key], over[key]) : over[key];
        }
        merged.headers = Object.assign({}, base.headers, plainHeaders((over || {}).headers));
        for (const group of ['common', ...METHODS]) {
            merged.headers[group] = Object.assign({}, (base.headers || {})[group], merged.headers[group]);
        }
        return merged;
    }
    const METHODS = ['delete', 'get', 'head', 'options', 'post', 'put', 'patch'];
    const plainHeaders = (headers) => (headers instanceof Map || headers instanceof Headers
        ? Object.fromEntries(headers.entries()) : headers);
    // Defaults can hold headers by method: { common: {...}, post: {...}, 'X-Mine': ... }
    function flatHeaders(headers, method) {
        const flat = new AxiosHeaders();
        if (!headers) return flat;
        for (const group of ['common', method]) if (group && isPlain(headers[group])) flat.set(headers[group]);
        for (const key of Object.keys(headers)) {
            if (key !== 'common' && !METHODS.includes(key)) flat.set(key, headers[key]);
        }
        return flat;
    }

    function applyAll(run, data, headers, status, config) {
        for (const each of [].concat(run || [])) data = each.call(config, data, headers, status);
        return data;
    }

    // What to send of `data`, as { text } or { base64 }, with its content type unless there is one.
    function bodyOf(data, headers) {
        const type = (name) => { if (!headers.has('Content-Type')) headers.set('Content-Type', name); };
        if (data === undefined || data === null) { headers.delete('Content-Type'); return {}; }
        const bytes = bytesOf(data);
        if (bytes) return { base64: toBase64(bytes) };
        if (data instanceof URLSearchParams) { type('application/x-www-form-urlencoded;charset=utf-8'); return { text: data.toString() }; }
        if (typeof data === 'object') {
            if (/^application\/x-www-form-urlencoded/i.test(headers.get('Content-Type') || '')) {
                return { text: serializeParams(data) };
            }
            type('application/json');
            return { text: JSON.stringify(data) };
        }
        type('application/x-www-form-urlencoded');
        const text = String(data);
        return { text: /^application\/json/i.test(headers.get('Content-Type')) && typeof data !== 'string' ? JSON.stringify(data) : text };
    }

    async function dispatch(config) {
        const throwIfCanceled = () => {
            if (config.cancelToken) config.cancelToken.throwIfRequested();
            if (config.signal && config.signal.aborted) throw new CanceledError(undefined, config);
        };
        throwIfCanceled();
        const method = String(config.method || 'get').toUpperCase();
        const headers = flatHeaders(config.headers, method.toLowerCase());
        config = Object.assign({}, config, { headers, method: method.toLowerCase() });
        const data = applyAll(config.transformRequest, config.data, headers, undefined, config);
        const body = method === 'GET' || method === 'HEAD' ? {} : bodyOf(data, headers);
        if (config.auth) {
            headers.set('Authorization', 'Basic ' + toBase64(encodeUtf8((config.auth.username || '') + ':' + (config.auth.password || ''))));
        }
        const binary = config.responseType === 'arraybuffer';
        const url = buildUrl(config);
        const request = { responseURL: url, res: { responseUrl: url } };
        let answer;
        try {
            answer = await send({
                method, url, headers: headers.toJSON(), body: body.text, bodyBase64: body.base64,
                timeout: Number(config.timeout) || 0,
                redirects: config.maxRedirects === undefined ? -1 : Number(config.maxRedirects),
                cookies: config.withCredentials !== false, binary,
            }, (abort) => {
                if (config.signal) whenAborted(config.signal, () => abort(new CanceledError(undefined, config)));
                if (config.cancelToken) config.cancelToken.promise.then((reason) => abort(reason));
            });
        } catch (e) {
            if (e instanceof CanceledError) throw e;
            const message = e.code === 'ECONNABORTED' && config.timeoutErrorMessage ? config.timeoutErrorMessage : e.message;
            throw Object.assign(new AxiosError(message, e.code || 'ERR_NETWORK', config, request), { cause: e });
        }
        throwIfCanceled();
        request.responseURL = request.res.responseUrl = answer.url;
        const response = {
            data: binary ? fromBase64(answer.body).buffer : answer.body,
            status: answer.status, statusText: answer.statusText,
            headers: responseHeaders(answer.headers), config, request,
        };
        const valid = !config.validateStatus || config.validateStatus(response.status);
        try {
            response.data = applyAll(config.transformResponse || parseBody, response.data, response.headers, response.status, config);
        } catch (e) {
            throw new AxiosError(e.message, 'ERR_BAD_RESPONSE', config, request, response);
        }
        if (!valid) {
            throw new AxiosError('Request failed with status code ' + response.status,
                response.status >= 500 ? 'ERR_BAD_RESPONSE' : 'ERR_BAD_REQUEST', config, request, response);
        }
        return response;
    }

    // Text that is JSON comes parsed, whatever type it was sent as, unless text was asked for.
    function parseBody(data) {
        if (typeof data !== 'string' || data === '' || (this.responseType && this.responseType !== 'json')) return data;
        try {
            return JSON.parse(data);
        } catch (e) {
            return this.responseType === 'json' ? null : data;
        }
    }

    function responseHeaders(lists) {
        const headers = new AxiosHeaders();
        for (const name of Object.keys(lists)) {
            headers.set(name, name === 'set-cookie' ? lists[name] : lists[name].join(', '));
        }
        return headers;
    }

    class Interceptors {
        constructor() { this._list = []; }
        use(done, failed) { this._list.push({ done, failed }); return this._list.length - 1; }
        eject(id) { if (this._list[id]) this._list[id] = null; }
        clear() { this._list = []; }
    }

    class CancelToken {
        constructor(executor) {
            let settle;
            this.promise = new Promise((resolve) => { settle = resolve; });
            executor((message) => {
                if (this.reason) return;
                this.reason = new CanceledError(message);
                settle(this.reason);
            });
        }
        throwIfRequested() { if (this.reason) throw this.reason; }
        static source() {
            let cancel;
            const token = new CancelToken((run) => { cancel = run; });
            return { token, cancel };
        }
    }

    const DEFAULTS = {
        timeout: 0,
        headers: { common: { Accept: 'application/json, text/plain, */*' } },
        validateStatus: (status) => status >= 200 && status < 300,
    };

    function createAxios(defaults) {
        const interceptors = { request: new Interceptors(), response: new Interceptors() };
        function request(url, config) {
            config = typeof url === 'string' ? Object.assign({}, config, { url }) : url || {};
            const merged = merge(axios.defaults, config);
            merged.headers = flatHeaders(merged.headers, String(merged.method || 'get').toLowerCase());
            let result = Promise.resolve(merged);
            for (const it of interceptors.request._list.slice().reverse()) if (it) result = result.then(it.done, it.failed);
            result = result.then(dispatch);
            for (const it of interceptors.response._list) if (it) result = result.then(it.done, it.failed);
            return result;
        }
        const axios = function (url, config) { return request(url, config); };
        axios.defaults = defaults;
        axios.interceptors = interceptors;
        axios.request = request;
        axios.getUri = (config) => buildUrl(merge(axios.defaults, config));
        for (const method of ['get', 'delete', 'head', 'options']) {
            axios[method] = (url, config) => request(Object.assign({}, config, { method, url }));
        }
        for (const method of ['post', 'put', 'patch']) {
            axios[method] = (url, data, config) => request(Object.assign({}, config, { method, url, data }));
            axios[method + 'Form'] = (url, data, config) => request(merge(
                { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } }, Object.assign({}, config, { method, url, data })));
        }
        axios.create = (config) => createAxios(merge(axios.defaults, config));
        return axios;
    }

    const axios = createAxios(DEFAULTS);
    Object.assign(axios, {
        AxiosError, CanceledError, Cancel: CanceledError, CancelToken, AxiosHeaders, VERSION: '1.0.0',
        isCancel: (value) => Boolean(value && value.__CANCEL__),
        isAxiosError: (value) => Boolean(value && value.isAxiosError),
        all: (list) => Promise.all(list),
        spread: (run) => (list) => run.apply(null, list),
        toFormData: () => { throw new Error('Form data is not supported'); },
    });
    axios.default = axios;
    internal.axios = axios;

    // --- fetch

    class Headers {
        constructor(init) {
            this._map = new Map();
            if (!init) return;
            const pairs = init instanceof Headers ? init.entries() : Array.isArray(init) ? init : Object.entries(init);
            for (const [name, value] of pairs) this.append(name, value);
        }
        append(name, value) {
            const key = String(name).toLowerCase();
            this._map.set(key, this._map.has(key) ? this._map.get(key) + ', ' + value : String(value));
        }
        set(name, value) { this._map.set(String(name).toLowerCase(), String(value)); }
        get(name) { const value = this._map.get(String(name).toLowerCase()); return value === undefined ? null : value; }
        has(name) { return this._map.has(String(name).toLowerCase()); }
        delete(name) { this._map.delete(String(name).toLowerCase()); }
        forEach(run, that) { this._map.forEach((value, name) => run.call(that, value, name, this)); }
        entries() { return this._map.entries(); }
        keys() { return this._map.keys(); }
        values() { return this._map.values(); }
        [Symbol.iterator]() { return this._map.entries(); }
    }

    class Response {
        constructor(body, init) {
            init = init || {};
            this._bytes = typeof body === 'string' ? encodeUtf8(body) : bytesOf(body || new Uint8Array(0));
            this.status = init.status === undefined ? 200 : init.status;
            this.statusText = init.statusText || '';
            this.headers = new Headers(init.headers);
            this.url = init.url || '';
            this.ok = this.status >= 200 && this.status < 300;
            this.redirected = false;
            this.type = 'default';
            this.bodyUsed = false;
        }
        _use() {
            if (this.bodyUsed) return Promise.reject(new TypeError('The body was read already'));
            this.bodyUsed = true;
            return Promise.resolve(this._bytes);
        }
        arrayBuffer() { return this._use().then((bytes) => bytes.slice().buffer); }
        text() {
            const charset = /charset=["']?([\w-]+)/i.exec(this.headers.get('content-type') || '');
            return this._use().then((bytes) => new TextDecoder(charset ? charset[1] : 'utf-8').decode(bytes));
        }
        json() { return this.text().then((text) => JSON.parse(text)); }
        clone() { return Object.assign(new Response(this._bytes.slice()), { ...this, bodyUsed: false }); }
    }

    define('Headers', Headers);
    define('Response', Response);
    define('fetch', async function (url, init) {
        init = init || {};
        const signal = init.signal;
        if (signal && signal.aborted) throw signal.reason;
        const method = String(init.method || 'GET').toUpperCase();
        const headers = new AxiosHeaders(Object.fromEntries(new Headers(init.headers).entries()));
        const body = method === 'GET' || method === 'HEAD' || init.body === undefined || init.body === null ? {}
            : typeof init.body === 'string' ? { text: init.body } : bodyOf(init.body, headers);
        if (body.text !== undefined && !headers.has('Content-Type')) headers.set('Content-Type', 'text/plain;charset=UTF-8');
        let answer;
        try {
            answer = await send({
                method, url: String(url), headers: headers.toJSON(), body: body.text, bodyBase64: body.base64,
                timeout: 0, redirects: -1, cookies: init.credentials !== 'omit', binary: true,
            }, signal && ((abort) => whenAborted(signal, abort)));
        } catch (e) {
            if (signal && signal.aborted) throw e;
            throw Object.assign(new TypeError('Network request failed: ' + e.message), { cause: e });
        }
        return new Response(fromBase64(answer.body), {
            status: answer.status, statusText: answer.statusText, url: answer.url,
            headers: Object.entries(answer.headers).map(([name, values]) => [name, values.join(', ')]),
        });
    });
})(internal);
