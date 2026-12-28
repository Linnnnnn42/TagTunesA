// Part of TagTunes. SPDX-License-Identifier: GPL-3.0-or-later
//
// The environment plugins run in, 4 of 4: the plugin as a CommonJS module, the libraries it can
// require, and the calls from the app. The interface is the one MusicFree documents for its plugins
// (https://musicfree.catcat.work/plugin/introduction.html); no code of MusicFree is in it.
(function (internal, global) {
    'use strict';

    const { host, axios, show } = internal;

    // --- require

    // Filled by the libraries' files (assets/plugins/lib), each a call of define(id, links, run) per
    // module: `links` says which module a name inside it means; false is a module left out.
    const modules = new Map();
    const loaded = new Map();
    function defineModule(id, links, run) { modules.set(id, { links, run }); }

    function runModule(id) {
        if (loaded.has(id)) return loaded.get(id).exports;
        const found = modules.get(id);
        const module = { exports: {}, id };
        loaded.set(id, module);
        const requireLinked = (name) => {
            const link = found.links[name];
            if (link === undefined) throw new Error('Cannot find module ' + name);
            return link === false ? {} : runModule(link);
        };
        found.run.call(module.exports, requireLinked, module, module.exports);
        return module.exports;
    }

    const LIBRARIES = ['cheerio', 'crypto-js', 'dayjs', 'he', 'qs', 'big-integer'];
    let index = null; // lib/index.json: { entries: { name: { files, main } } }
    function requireLibrary(name) {
        if (!index) index = JSON.parse(host('asset', 'lib/index.json') || '{"entries":{}}').entries;
        const entry = index[name];
        if (!entry) return undefined;
        for (const file of entry.files) {
            if (loaded.has(file)) continue;
            loaded.set(file, null);
            new Function('define', host('asset', 'lib/' + file))(defineModule);
        }
        return runModule(entry.main);
    }

    // MusicFree's storage: strings by key, kept by the app for each plugin.
    const kept = new Map();
    const MAX_STORED = 1 << 20;
    let stored = 0;
    const storage = {
        getItem(key) { const value = kept.get(String(key)); return value === undefined ? null : value; },
        setItem(key, value) {
            key = String(key);
            value = String(value);
            const size = stored - (kept.has(key) ? key.length + kept.get(key).length : 0) + key.length + value.length;
            if (size > MAX_STORED) { global.console.warn('The storage is full: ' + key + ' was not kept'); return; }
            stored = size;
            kept.set(key, value);
            save(key, value);
        },
        removeItem(key) {
            key = String(key);
            if (!kept.has(key)) return;
            stored -= key.length + kept.get(key).length;
            kept.delete(key);
            save(key, null);
        },
    };
    function save(key, value) {
        if (value === null) host('store', key);
        else host('store', key, value);
    }
    const session = new Map();
    storage.session = {
        getItem: (key) => (session.has(String(key)) ? session.get(String(key)) : null),
        setItem: (key, value) => { session.set(String(key), String(value)); },
        removeItem: (key) => { session.delete(String(key)); },
    };

    // Old plugins ask for this one; it never did anything there either.
    const cookies = {
        get: async () => ({}), getAll: async () => ({}), set: async () => true, setFromResponse: async () => true,
        clearAll: async () => true, clearByName: async () => true, flush: async () => {},
    };

    function requireForPlugin(name) {
        switch (name) {
            case 'axios': return axios;
            case 'musicfree/storage': case '@musicfree/storage': return storage;
            case '@react-native-cookies/cookies': return Object.assign({ default: cookies }, cookies);
        }
        const library = LIBRARIES.includes(name) ? requireLibrary(name) : undefined;
        if (library === undefined) throw new Error('Cannot find module \'' + name + '\': plugins cannot use it here');
        return library;
    }

    // --- The plugin

    // Under both names where the interface renamed one; the new one first.
    const METHODS = {
        search: ['search'], getMusicInfo: ['getMusicInfo'], getLyric: ['getLyric'], getAlbumInfo: ['getAlbumInfo'],
        getArtistWorks: ['getArtistWorks'], importMusicItem: ['importMusicItem'],
        importPlaylist: ['importPlaylist', 'importMusicSheet'],
        getPlaylistInfo: ['getPlaylistInfo', 'getMusicSheetInfo'],
        getMusicComments: ['getMusicComments'],
    };
    const FACTS = ['platform', 'version', 'author', 'description', 'srcUrl', 'defaultSearchType', 'supportedSearchType',
        'userVariables', 'hints'];
    let plugin = null;

    function nameOf(method) {
        return (METHODS[method] || []).find((name) => typeof plugin[name] === 'function');
    }

    function fail(id, kind, error) {
        let message;
        try {
            // QuickJS throws null when there is no memory left even for an error.
            message = error === null ? 'out of memory' : error instanceof Error ? show(error) : typeof error === 'string' ? error : show(error);
            if (error && error.stack) host('log', 'error', message + '\n' + error.stack);
        } catch (e) {
            message = 'An error that cannot be shown';
        }
        host('failed', id, kind, String(message));
    }

    const commands = {
        load(id, environment, source) {
            try {
                const given = JSON.parse(environment);
                for (const key of Object.keys(given.storage)) {
                    kept.set(key, given.storage[key]);
                    stored += key.length + given.storage[key].length;
                }
                const env = {
                    getUserVariables: () => Object.assign({}, given.variables),
                    get userVariables() { return Object.assign({}, given.variables); },
                    os: given.os, appVersion: given.appVersion, lang: given.lang,
                    capabilities: { structuredLyric: true },
                };
                internal.define('process', { env: {} });
                const module = { exports: {} };
                new Function('require', 'module', 'exports', 'env', 'process', '"use strict";' + source)
                    .call(module.exports, requireForPlugin, module, module.exports, env, { env });
                plugin = module.exports;
                if (plugin && !plugin.platform && plugin.default) plugin = plugin.default;
                if (!plugin || typeof plugin.platform !== 'string' || !plugin.platform.trim()) {
                    throw new Error('It exports no platform');
                }
                const facts = { methods: Object.keys(METHODS).filter(nameOf) };
                for (const key of FACTS) facts[key] = plugin[key];
                host('done', id, JSON.stringify(facts));
            } catch (e) {
                fail(id, 'NotLoaded', e);
            }
        },

        call(id, method, args) {
            const name = nameOf(method);
            if (!name) { host('failed', id, 'NoSuchMethod', method); return; }
            new Promise((resolve) => resolve(plugin[name].apply(plugin, JSON.parse(args))))
                .then((value) => (method === 'getLyric' ? withLyricsFile(value) : value))
                .then((value) => {
                    const text = JSON.stringify(value);
                    host('done', id, text === undefined ? 'null' : text);
                })
                .catch((e) => fail(id, 'Threw', e));
        },

        reply(id, outcome, text) { internal.reply(Number(id), outcome, text); },
        timer(id) { internal.fireTimer(Number(id)); },
    };

    // An old way to give lyrics: the address of their file.
    async function withLyricsFile(lyrics) {
        if (!lyrics || typeof lyrics !== 'object' || lyrics.rawLrc || !/^https?:\/\//i.test(lyrics.lrc)) return lyrics;
        return Object.assign({}, lyrics, { rawLrc: (await axios.get(lyrics.lrc, { responseType: 'text' })).data });
    }

    Object.defineProperty(global, '__plugin', { value: (command, ...args) => commands[command](...args) });
    Reflect.deleteProperty(global, 'internal');
    Reflect.deleteProperty(global, '__host');
})(internal, globalThis);
