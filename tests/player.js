var window = {};
var now = 1000;
Date.now = () => now;
performance.now = () => now;
var observed;
var PerformanceObserver = function (callback) { observed = callback; this.observe = function () {}; };
var mode = false, picked = false, centered = false;
var video = {
    readyState: 4, volume: 1, muted: false, paused: true, src: 'movie', currentTime: 3, duration: 60,
    play: function () { this.paused = false; return Promise.resolve(); },
    pause: function () { this.paused = true; },
    matches: function (s) { return s === 'video'; },
    isConnected: true,
    classList: { add: function () {}, remove: function () {} },
    scrollIntoView: function () { centered = true; }
};
var choice = {
    textContent: 'Track A', matches: function (selector) { return this.paid && selector.includes('b-prem_translator'); },
    closest: function (selector) { return this.matches(selector) ? this : null; },
    querySelector: function () { return null; },
    classList: {add() {}, remove() {}, contains: name => name === "active" && picked},
    click: function () {picked = true;}
};
var locked = Object.assign({}, choice, {
    textContent: 'Track B', paid: true,
    classList: {add() {}, remove() {}, contains: name => name === 'active' && !picked},
    click: () => { throw Error('clicked paid translation'); }
});
var seasons = [], episodes = [];
var tracks = [locked, choice, Object.assign({}, choice, {textContent:'Premium'})];
var qualities = ['720p', '<span class="pjs-prem-quality">1080p Ultra</span>', '2160p', '1080p'];
var quality = 0, changes = 0;
window.CDNPlayer = {
    api(command, index) {
        if (command === 'qualities') return qualities;
        if (command !== 'quality') return;
        if (index === undefined) return qualities[quality];
        if (qualities[index].includes('prem')) throw Error('paid quality');
        quality = index;
        changes++;
    }
};
var infoRows = [];
var listeners = {};
function emit(name, target) { (listeners[name] || []).forEach(callback => callback({type: name, target})); }
var document = {
    addEventListener: function (name, callback) { (listeners[name] = listeners[name] || []).push(callback); },
    documentElement: {classList: {toggle: function (name, value) {mode = value;}, contains: () => false}},
    createElement: function () { return {}; },
    head: { appendChild: function () {} },
    querySelector: function (sel) { return sel === 'video' ? video : null; },
    querySelectorAll: function (sel) {
        if (sel === 'tr > :first-child, dt, div > :first-child, li > :first-child')
            return infoRows.map(r => Object.assign(r.cells[0], {nextElementSibling: r.cells[1]}));
        if (sel.includes('#simple-seasons-tabs')) return seasons;
        if (sel.includes('#simple-episodes-tabs')) return episodes;
        if (sel === '.b-translator__item') return tracks;
        if (sel.includes('translator')) return [choice].concat(tracks);
        return [];
    }
};
// The site's player pauses the film for a break in another video, then reloads the film and plays it.
function checkBreak(tv) {
    const query = document.querySelector;
    const interlude = Object.assign({}, video, {src: '', currentTime: 0, duration: NaN, readyState: 0});
    let videos = [video];
    const box = {matches: () => false, querySelectorAll: sel => sel === 'video' ? videos : [], querySelector: () => null,
        classList: {add() {}, remove() {}}, innerText: '', contains: () => true, scrollIntoView() {}};
    document.querySelector = sel => sel === '#cdnplayer' ? box : null;
    function begin() {
        videos = [video];
        Object.assign(video, {currentTime: 5, duration: 60, readyState: 4});
        tv('play');
        video.paused = true;
        interlude.paused = false;
        videos = [video, interlude];
    }
    function reload() {
        videos = [video];
        Object.assign(video, {currentTime: 0, duration: NaN, readyState: 0});
        video.paused = false;
        emit('play', video);
    }
    function load() {
        Object.assign(video, {duration: 60, readyState: 4});
        emit('loadedmetadata', video);
        video.paused = false;
        emit('playing', video);
    }
    tv('page');
    for (const ended of [true, false]) {
        // Equal lengths ensure the ended flag alone is enough to release the old video.
        const duration = ended ? 60 : 15;
        const preRoll = Object.assign({}, video, {duration, currentTime: 0});
        videos = [preRoll];
        tv('play');
        Object.assign(preRoll, {paused: true, ended, currentTime: ended ? duration : 12});
        Object.assign(video, {paused: false, currentTime: 5, duration: 60});
        videos = [preRoll, video];
        tv('seek', 10);
        if (video.currentTime !== 15 || preRoll.currentTime !== (ended ? duration : 12))
            throw Error('seek the main film after a ' + (ended ? 'finished' : 'paused') + ' pre-roll');
        tv('page');
    }
    begin();
    video.currentTime = 35;
    emit('timeupdate', video);
    reload();
    if (tv('seek', 10) !== false) throw Error('reject a first seek without a reliable position');
    load();
    if (video.currentTime !== 0) throw Error('do not enforce a fabricated checkpoint');
    begin();
    let result = tv('seek', 10);
    if (result.paused || result.position !== 15 || result.duration !== 60) throw Error('seek the film during a break');
    Object.assign(interlude, {duration: 15, readyState: 4});
    if (tv('seek', 1).position !== 16 || tv('seek', -1).position !== 15)
        throw Error('keep seeking the film once the shorter break loads');
    if (!video.paused || interlude.currentTime !== 0) throw Error('do not skip the break');
    reload();
    result = tv('seek', 10);
    if (result.paused || result.position !== 25 || result.duration !== 60) throw Error('seek while the film reloads');
    load();
    if (video.paused || video.currentTime !== 25) throw Error('keep playing from the target after a break');
    begin();
    if (!tv('pause').paused || !interlude.paused) throw Error('pause during a break');
    if (!tv('seek', 10).paused) throw Error('seek while paused during a break');
    reload();
    load();
    if (!video.paused || video.currentTime !== 15) throw Error('stay paused after a break');
    if (tv('play').paused) throw Error('resume after a break');
    emit('playing', video);
    if (video.paused) throw Error('release the pause');
    tv('pause');
    tv('page');
    video.paused = false;
    emit('play', video);
    if (video.paused) throw Error('site controls can play');
    tv('page');
    begin();
    Object.assign(interlude, {currentTime: 4, duration: 15, readyState: 4});
    for (const action of ['progress', 'playback', 'status']) {
        const state = tv(action);
        if (state.position !== 5 || state.duration !== 60) throw Error('report the film during a break: ' + action);
    }
    if (tv('pause').position !== 5) throw Error('show the film when paused during a break');
    reload();
    load();
    if (tv('progress').position !== 0) throw Error('report the film after a break');
    // The site's player takes over from the app's own and starts with a break.
    for (const readyState of [4, 0]) {
        tv('page');
        videos = [video];
        Object.assign(video, {currentTime: 0, duration: readyState ? 60 : NaN, readyState, paused: true});
        tv('play', 25);
        reload();
        load();
        if (video.currentTime !== 25 || video.paused) throw Error('continue at the given position after a break');
    }
    tv('page');
    document.querySelector = query;
    Object.assign(video, {currentTime: 45, duration: 60, readyState: 4});
}
async function checkPlayer() {
    const tv = window.rezkaTV;
    // Loading the script already asked the site to switch, so replay a slow switch from the paid track.
    const activate = choice.click;
    picked = false;
    choice.click = () => {};
    for (let i = 0; i < 2; i++, now += 60000) {
        const state = tv('status');
        if (state.ready || !state.blocked || state.paidOnly) throw Error('switching to a free track is not paid only');
    }
    choice.click = activate;
    const media = document.querySelector;
    document.querySelector = sel => sel === '#cdnplayer' ? {matches: () => false, querySelectorAll: () => [],
        querySelector: () => null, classList: {add() {}, remove() {}}, innerText: ''} : null;
    picked = true;
    document.readyState = 'interactive';
    if (tv('status', null, null, true).ready) throw Error('own player opened before the page made its player');
    document.readyState = 'complete';
    if (!tv('status', null, null, true).ready) throw Error('own player without a page video');
    document.querySelector = media;
    picked = true;
    const loaded = qualities;
    qualities = ['1080p Premium'];
    if (tv('status').ready || tv('status').paidOnly) throw Error('old paid qualities while loading');
    qualities = loaded;
    const row = (...values) => ({cells: values.map(textContent => ({textContent, querySelectorAll: () => []}))});
    infoRows = [
        row('Год выхода:', ' 2024 '),
        row('Режиссер:', 'Анна\n  Примерова'),
        row('Рейтинги:', 'IMDb: 8.1 КП: 7.5'),
        row('Жанр:', ' '), row('Нет данных'), row('Реклама:', 'Пропустить')
    ];
    if (tv('details').lines.join('\n') !== 'Год выхода: 2024\nРежиссер: Анна Примерова\nРейтинги: IMDb: 8.1 КП: 7.5')
        throw Error('title details');
    infoRows = [row('Рейтинги:', 'IMDb: 8.1КП: 7.5')];
    infoRows[0].cells[1].querySelectorAll = sel => sel === '.b-post__info_rates'
        ? [{textContent: 'IMDb: 8.1'}, {textContent: 'КП: 7.5'}] : [];
    if (tv('details').lines[0] !== 'Рейтинги: IMDb: 8.1\nКП: 7.5') throw Error('separate ratings');
    infoRows = [];
    const select = document.querySelector;
    document.querySelector = s => s === '.b-post__origtitle' ? {textContent:' Sample (2024) '} : select(s);
    if (tv('details').original !== 'Sample (2024)') throw Error('original title and year');
    document.querySelector = select;
    if (tv('details').lines.length || !video.paused || !mode) throw Error('empty details or playback changed');
    const cast = 'Актёр, '.repeat(85) + 'Актриса и другие';
    const fields = [
        ['Рейтинги', 'IMDb: 7.3 (1 245)\nКинопоиск: 7.1 (321)'],
        ['Слоган', 'Пример: начало'], ['Дата выхода', '3 марта 2024 года'],
        ['Страна', 'Италия, Испания'], ['Режиссер', 'Анна Примерова'],
        ['Жанр', 'Драма, Комедия'], ['В качестве', '720p'], ['В переводе', 'Студия А, Студия Б'],
        ['Возраст', '12+'], ['Время', '95 мин.'], ['Из серии', 'Фильмы о путешествиях']
    ];
    const table = {rows: fields.map(([name, value]) => row(name + ':', value))};
    table.rows[0].cells[1].querySelectorAll = () => fields[0][1].split('\n').map(textContent => ({textContent}));
    table.rows.push(row('В ролях актеры: ' + cast), row('Бюджет:', ' '));
    const expected = fields.map(pair => pair.join(': ')).concat('В ролях актеры: ' + cast,
        'Рейтинг сайта: 8.12 (173)', 'Описание: История путешествия.');
    const full = {
        querySelector(sel) {
            if (sel === '.b-post__info') return table;
            if (sel === '.b-post__origtitle') return {textContent:'Sample'};
            if (sel === '.b-post__description_text') return {textContent:'История путешествия.'};
            if (sel === '.b-post__rating_table [itemprop="average"]') return {textContent:'8.12'};
            if (sel === '.b-post__rating_table [itemprop="votes"]') return {textContent:'173'};
            return null;
        }
    };
    document.querySelector = full.querySelector;
    if (JSON.stringify(tv('details').lines) !== JSON.stringify(expected)) throw Error('complete title table');
    document.querySelector = select;
    document.location = new URL('https://tv.example/films/drama/42-sample/7-audio.html');
    const requests = [];
    window.fetch = async (url, options) => {
        requests.push({url, options});
        return {ok: true, text: async () => 'synthetic title'};
    };
    const create = document.createElement;
    document.createElement = tag => tag === 'template' ? {content:full} : create(tag);
    if (!tv('details').pending || !tv('details').pending) throw Error('wait for full title');
    await new Promise(resolve => setTimeout(resolve, 0));
    const fetched = tv('details');
    if (fetched.pending || fetched.original !== 'Sample' || JSON.stringify(fetched.lines) !== JSON.stringify(expected))
        throw Error('translation page details');
    if (requests.length !== 1 || requests[0].url !== 'https://tv.example/films/drama/42-sample.html' ||
        requests[0].options.mode !== 'same-origin' || requests[0].options.redirect !== 'error')
        throw Error('single same-site details request');
    document.location = new URL('https://tv.example/series/drama/77-other/8-track.html');
    document.querySelector = s => s === 'meta[property="og:duration"]' ? {content:'3120'} : select(s);
    window.fetch = async () => ({ok:false});
    if (!tv('details').pending) throw Error('new title must not use previous metadata');
    await new Promise(resolve => setTimeout(resolve, 0));
    const fallback = tv('details');
    if (fallback.pending || fallback.original || fallback.lines.join() !== 'Время: 52 мин.')
        throw Error('translation page fallback after HTTP error');
    document.querySelector = select;
    document.createElement = create;
    delete window.fetch;
    delete document.location;
    if (!mode || !tv('status').ready || tv('list',0).length !== 1) throw Error('TV mode or paid filtering');
    if (!picked) throw Error('switch away from paid default');
    if (tv('status').episodeLabel) throw Error('film should not have an episode label');
    if (tv('status').selected.join('|') !== 'Track A||') throw Error('selected film audio');
    seasons = [Object.assign({}, choice, {textContent:'2 сезон'})];
    if (tv('status').episodeLabel) throw Error('do not guess an episode');
    episodes = [Object.assign({}, choice, {textContent:'7 серия'})];
    if (tv('status').episodeLabel !== 'Сезон 2 · Серия 7') throw Error('selected season and episode');
    if (tv('status').selected.join('|') !== 'Track A|2|7') throw Error('selected series options');
    episodes[0].textContent = '8';
    if (tv('status').episodeLabel !== 'Сезон 2 · Серия 8') throw Error('changed episode');
    const savedEpisode = tv('status').episodeChoices;
    if (JSON.stringify(savedEpisode) !== '["2","8"]') throw Error('remember episode for audio switch');
    for (const list of [seasons, episodes]) {
        const selected = list[0];
        let active = false;
        list[0] = Object.assign({}, selected, {
            classList: {add() {}, remove() {}, contains: name => name === 'active' && active},
            click: () => {active = true;}
        });
    }
    for (const src of ['season2', 'episode8']) {
        const restoring = tv('status', savedEpisode);
        if (restoring.ready || !restoring.restoring) throw Error('hold controls while restoring episode');
        if (tv('status', savedEpisode).ready) throw Error('wait for replacement media');
        video.currentSrc = src;
    }
    if (!tv('status', savedEpisode).ready) throw Error('restored episode ready');
    const checkpoint = {position: 37.25, paused: true};
    if (!tv('status', ['missing','8'], checkpoint).ready || video.currentTime !== 3)
        throw Error('never seek a different episode');
    video.paused = false;
    if (tv('status', savedEpisode, checkpoint).ready || !video.paused || video.currentTime !== 37.25)
        throw Error('seek to paused checkpoint before unlocking');
    video.seeking = true;
    if (tv('status', savedEpisode, checkpoint).ready) throw Error('seek still pending');
    video.seeking = false;
    if (!tv('status', savedEpisode, checkpoint).ready || !video.paused) throw Error('stay paused');
    checkpoint.paused = false;
    if (!tv('status', savedEpisode, checkpoint).ready || video.paused) throw Error('resume playing checkpoint');
    video.paused = true;
    video.currentTime = 3;
    video.readyState = 2;
    if (tv('status').ready) throw Error('wait for playable data');
    video.readyState = 3;
    if (!tv('status').ready) throw Error('can play');
    video.error = {code: 3};
    if (tv('status').ready || !tv('status').mediaError) throw Error('failed media');
    video.error = null;
    video.readyState = 4;
    video.currentTime = 0;
    if (tv('status').hasFrame !== false) throw Error('keep film poster before playback');
    video.paused = false;
    video.readyState = 1;
    const makeNode = document.createElement;
    let readable = true, added = null;
    document.body = {appendChild: node => { added = node; }};
    document.createElement = () => ({
        getContext: () => ({drawImage() {}}), remove() { added = null; },
        toDataURL() { if (!readable) throw Error('tainted'); return 'data:image/jpeg;base64,AA=='; }
    });
    const size = video.videoWidth, state = video.readyState;
    video.videoWidth = 3840; video.videoHeight = 2160; video.readyState = 4;
    if (tv('frame') !== 'data:image/jpeg;base64,AA==' || added) throw Error('return the last frame');
    readable = false;
    if (tv('frame') !== null || added.className !== 'tv-still' || added.width !== 1920 || added.height !== 1080)
        throw Error('keep an unreadable frame on the page');
    tv('page');
    if (added) throw Error('remove the frame from the site page');
    video.readyState = 0;
    if (tv('frame') !== null || added) throw Error('no frame before the video loads');
    video.videoWidth = size; video.readyState = state;
    document.createElement = makeNode;
    tv('status');
    if (tv('hasFrame') !== false) throw Error('keep film poster while buffering');
    if (tv('playback').buffering !== true) throw Error('buffering before first frame');
    video.readyState = 3;
    video.videoWidth = 1280;
    if (tv('hasFrame') !== false) throw Error('keep film poster until playback advances');
    video.currentTime = 0.1;
    if (!tv('hasFrame') || !tv('status').hasFrame) throw Error('reveal video on playback');
    if (tv('playback').buffering !== false) throw Error('clear buffering on playback');
    video.readyState = 2;
    if (!tv('playback').buffering) throw Error('buffering mid-playback');
    for (const field of ['paused', 'ended', 'error']) {
        video[field] = true;
        if (tv('playback').buffering) throw Error('unexpected buffering when ' + field);
        video[field] = false;
    }
    video.readyState = 3;
    if (tv('playback').buffering) throw Error('clear buffering after recovery');
    if (tv('status').episodeLabel !== 'Сезон 2 · Серия 8') throw Error('episode during playback');
    seasons = episodes = [];
    if (tv('status').episodeLabel) throw Error('clear episode when selection disappears');
    if (tv('status').selected.join('|') !== 'Track A||') throw Error('clear selected options');
    video.paused = true;
    video.currentTime = 3;
    const ranges = [[0, 7.5], [12, 24]];
    video.buffered = {length: 2, start: i => ranges[i][0], end: i => ranges[i][1]};
    if (tv('status').bufferedUntil !== 7.5 || tv('playback').bufferedUntil !== 7.5)
        throw Error('show only continuous buffer on both timelines');
    ranges[0][1] = 9;
    if (tv('playback').bufferedUntil !== 9) throw Error('buffer grows while paused');
    if (tv('playback').bufferingPercent !== 100) throw Error('cap buffering progress');
    ranges[0][1] = 4.5;
    if (tv('playback').bufferingPercent !== 50) throw Error('partial buffering progress');
    video.currentTime = 10;
    if (tv('playback').bufferedUntil !== 0) throw Error('no buffer across a gap');
    if (tv('playback').bufferingPercent !== 0) throw Error('no buffering progress inside a gap');
    if (tv('seek', 10).bufferedUntil !== 24) throw Error('buffer after seek');
    video.currentTime = 3;
    video.buffered = {length: 0};
    if (tv('status').bufferedUntil !== 0) throw Error('empty buffer');
    const query = document.querySelector;
    document.querySelector = () => null;
    if (tv('hasFrame') !== null) throw Error('release poster for inaccessible video');
    if (tv('playback') !== null) throw Error('no buffering state for inaccessible video');
    if (tv('volume', 5) !== null) throw Error('inaccessible volume');
    if (tv('status').ready || tv('status').regionBlocked) throw Error('missing player is not a region block');
    const box = {
        innerText: 'К сожалению, это видео не доступно\n в вашем регионе\nПодробнее (п.8)',
        matches: () => false, querySelector: () => null, querySelectorAll: () => [],
        classList: {add() {}, remove() {}}
    };
    document.querySelector = sel => sel === '#player' ? box : null;
    if (tv('status').ready || !tv('status').regionBlocked) throw Error('explain region block');
    box.innerText = 'Загрузка';
    if (tv('status').ready || tv('status').regionBlocked) throw Error('empty player is still loading');
    box.innerText = 'Плеер не найден';
    if (tv('status', null, null, true).ready) throw Error('a missing-player message is not a ready player');
    if (!tv('status', null, null, true, true).ready) throw Error('keep controls for an open native stream');
    if (tv('status', null, null, true, false).ready) throw Error('wait for a new stream after closing');
    if (tv('hasFrame') !== false) throw Error('keep the poster over the missing-player message');
    document.querySelector = query;
    if (!tv('status', null, null, true).ready) throw Error('pick up the late player');
    if (tv('status').regionBlocked) throw Error('playable video is not region blocked');
    if (quality !== 3 || tv('status').groups[3] !== 3 ||
        tv('list',3).join('|') !== '720p|2160p|✓  1080p') throw Error('free 1080p default');
    if (!tv('pick',3,1) || quality !== 2) throw Error('manual quality index');
    if (tv('status').ready) throw Error('old video still playable during quality switch');
    video.currentSrc = 'quality2';
    if (!tv('status').ready) throw Error('replacement quality ready');
    if (quality !== 2 || changes !== 2) throw Error('preserve manual choice');
    qualities = ['480p','720p','360p','1080p Premium'];
    quality = 0;
    tv('status');
    if (quality !== 1) throw Error('highest free fallback');
    qualities = ['1080p Premium'];
    if (tv('status').ready || tv('play') !== 'blocked' || tv('list',3).length) throw Error('paid quality only');
    if (tv('status').paidOnly) throw Error('wait before reporting paid only');
    now += 5000;
    if (!tv('status').paidOnly) throw Error('report paid quality only');
    qualities = [];
    if (!tv('status').ready || tv('status').paidOnly || tv('status').groups[3]) throw Error('no quality menu');
    picked = false;
    tracks = [locked];
    if (tv('status').ready || tv('play') !== 'blocked' || !video.paused) throw Error('paid only');
    now += 5000;
    if (!tv('status').paidOnly) throw Error('report paid translation only');
    tracks = [choice];
    tv('pick',0,0);
    if (tv('status').ready) throw Error('old track cannot satisfy a new selection');
    video.currentSrc = 'new-track';
    if (!tv('status').ready) throw Error('new track ready');
    delete video.currentSrc;
    if (!picked || !tv('play') || video.paused) throw Error('track or play');
    const paused = tv('toggle');
    if (!paused.paused || paused.position !== 3 || paused.duration !== 60) throw Error('pause timeline');
    const menu = tv('status');
    if (!menu.ready || menu.playing || menu.groups[0] !== 1 || menu.position !== paused.position ||
        menu.duration !== paused.duration || !video.paused) throw Error('paused menu');
    if (tv('play').paused !== false) throw Error('resume from menu');
    if (!tv('toggle').paused || tv('toggle').paused !== false) throw Error('resume after toggle');
    if (!tv('pause').paused || !tv('playback').paused) throw Error('media pause');
    if (tv('volume', -5) !== 95 || video.volume !== 0.95 || !video.paused || video.currentTime !== 3)
        throw Error('volume while paused');
    if (tv('volume', 10) !== 100 || tv('volume', -105) !== 0 || video.volume !== 0)
        throw Error('volume bounds');
    video.muted = true;
    video.volume = 1;
    if (tv('volume', -5) !== 0 || tv('volume', 5) !== 5 || video.muted || video.volume !== 0.05)
        throw Error('raise muted volume from silence');
    function checkSeek(offset, expected) {
        const result = tv('seek', offset);
        if (!result.paused || !video.paused || video.currentTime !== expected ||
            result.position !== expected || result.duration !== 60) throw Error('seek feedback');
    }
    checkSeek(-10, 0);
    checkSeek(10, 10);
    checkSeek(10, 20);
    checkSeek(-10, 10);
    video.currentTime = 55;
    checkSeek(10, 60);
    if (tv('play').paused !== false || tv('seek', -10).paused !== false) throw Error('playing seek');
    if (tv('volume', 5) !== 10 || video.paused) throw Error('volume during playback');
    video.duration = Infinity;
    const live = tv('pause');
    if (!live.paused || live.duration !== 0) throw Error('pause without duration');
    if (tv('seek', -10) !== false) throw Error('unknown duration');
    video.duration = 60;
    checkBreak(tv);
    // The app's own player reads the address the site's player uses.
    // The address must belong to the selected video, whose length matches its playlist.
    const lengths = {};
    window.fetch = async url => ({ok: true, text: async () => '#EXTM3U\n#EXTINF:' + (lengths[url] - 6) +
        ',\na.ts\n#EXTINF:6.0,\nb.ts\n'});
    const settle = () => new Promise(resolve => setTimeout(resolve, 0));
    const manifest = (name, seconds, initiatorType = 'xmlhttprequest') => {
        lengths[name] = seconds;
        observed({getEntries: () => [{name, initiatorType, startTime: now}]});
    };
    const resolve = async () => { tv('source'); await settle(); return tv('source'); };
    qualities = ['720p', '1080p'];
    quality = 1;
    video.src = 'https://cdn.example/a.mp4';
    video.paused = false;
    if (tv('source').url !== video.src || !video.paused) throw Error('direct address and paused page');
    tv('pick', 3, 0);
    if (!tv('source').pending) throw Error('wait for the new quality');
    video.src = 'blob:https://tv.example/1';
    if (!tv('source').pending) throw Error('wait for the scripted playlist');
    manifest('https://cdn.example/seg-1.ts', 60);
    manifest('http://cdn.example/plain.m3u8', 60);
    if (!(await resolve()).pending) throw Error('ignore segments and insecure playlists');
    // The site tried a direct HLS video before attaching the selected scripted blob.
    manifest('https://cdn.example/direct.m3u8', 60, 'video');
    if (!(await resolve()).pending) throw Error('direct video is not the blob playlist');
    manifest('https://cdn.example/720.mp4:hls:manifest.m3u8', 60);
    if ((await resolve()).url !== 'https://cdn.example/720.mp4:hls:manifest.m3u8') throw Error('scripted playlist');
    // Unrelated requests arrive before the site has switched to the next episode.
    now += 1000;
    const listed = episodes;
    episodes = [Object.assign({}, choice, {textContent: '2', classList: {add() {}, remove() {}, contains: () => false}})];
    tv('pick', 2, 0);
    manifest('https://cdn.example/720.mp4:hls:manifest.m3u8', 60);
    manifest('https://ads.example/preload.m3u8', 15);
    if (!(await resolve()).pending) throw Error('unrelated playlists before the episode changes');
    video.src = 'blob:https://tv.example/2';
    video.duration = NaN;
    if (!(await resolve()).pending) throw Error('wait for the new video to load');
    video.duration = 45;
    if (!(await resolve()).pending) throw Error('unrelated playlists after the episode changes');
    manifest('https://cdn.example/episode-2.m3u8', 45.4, 'fetch');
    if ((await resolve()).url !== 'https://cdn.example/episode-2.m3u8') throw Error('playlist of the new episode');
    manifest('https://cdn.example/other.m3u8', 45);
    if (tv('source').url !== 'https://cdn.example/episode-2.m3u8') throw Error('keep the address of the same video');
    tv('pick', 2, 0);
    video.src = 'blob:https://tv.example/3';
    manifest('https://cdn.example/x.m3u8', 45);
    manifest('https://cdn.example/y.m3u8', 45);
    if (await resolve() !== null) throw Error('fall back when two playlists fit');
    episodes = listed;
    video.duration = 60;
    tv('pick', 3, 1);
    // Time spent in the menu does not count towards the wait.
    now += 60000;
    if (!tv('source').pending) throw Error('do not reuse the previous playlist');
    now += 10000;
    if (tv('source') !== null) throw Error('give up on a missing address');
    // The server can stall any playlist request for many seconds, including the app's length check.
    const answer = window.fetch;
    let stalled = 0;
    const reselect = (name, seconds) => {
        now += 1000;
        tv('pick', 3, quality ? 0 : 1);
        video.src = 'blob:https://tv.example/' + name;
        video.duration = seconds;
    };
    window.fetch = () => { stalled++; return new Promise(() => {}); };
    reselect('stalled-check', 60);
    manifest('https://cdn.example/stalled-check.m3u8', 60);
    if (!(await resolve()).pending) throw Error('give the length check a moment');
    now += 2000;
    if (tv('source').url !== 'https://cdn.example/stalled-check.m3u8' || stalled !== 1)
        throw Error('use the only playlist when its length check stalls');
    reselect('stalled-two', 60);
    manifest('https://cdn.example/stalled-a.m3u8', 60);
    manifest('https://cdn.example/stalled-b.m3u8', 60);
    await resolve();
    now += 2000;
    if (!(await resolve()).pending) throw Error('do not guess between unchecked playlists');
    now += 10000;
    if (tv('source') !== null) throw Error('give up on unchecked playlists');
    window.fetch = async () => { throw Error('offline'); };
    reselect('failed-check', 60);
    manifest('https://cdn.example/failed-check.m3u8', 60);
    await resolve();
    now += 2000;
    if (tv('source').url !== 'https://cdn.example/failed-check.m3u8') throw Error('use the only playlist when its check fails');
    // An advert's playlist can forbid the check. It must not hide the one that fits.
    window.fetch = url => url.includes('//ads.') ? Promise.reject(Error('CORS')) : answer(url);
    reselect('advert', 60);
    manifest('https://ads.example/closed.m3u8', 15);
    manifest('https://cdn.example/after-advert.m3u8', 60);
    if ((await resolve()).url !== 'https://cdn.example/after-advert.m3u8') throw Error('ignore an unreadable advert');
    window.fetch = answer;
    // An unreadable advert is not the video just because the video's own playlist did not fit.
    window.fetch = url => url.includes('//ads.') ? Promise.reject(Error('CORS')) : answer(url);
    reselect('mismatch', 60);
    manifest('https://ads.example/closed-2.m3u8', 15);
    manifest('https://cdn.example/mismatch.m3u8', 57);
    await resolve();
    now += 2000;
    if (!(await resolve()).pending) throw Error('do not open an advert when the playlist does not fit');
    window.fetch = answer;
    // Each playlist gets its own time for the check, even when it appears late.
    reselect('late', 60);
    await resolve();
    now += 5000;
    manifest('https://ads.example/late.m3u8', 15);
    if (!tv('source').pending) throw Error('check a late playlist before using it');
    await settle();
    if (!tv('source').pending) throw Error('reject a late advert');
    reselect('broken', NaN);
    video.error = {code: 4};
    if (tv('source') !== null) throw Error('do not wait for a video that failed to load');
    delete video.error;
    // The app hides the poster 30 seconds after playback was requested.
    tv('pick', 3, quality ? 0 : 1);
    tv('source');
    now += 8000;
    video.src = 'blob:https://tv.example/slow-steps';
    video.duration = NaN;
    if (!tv('source').pending) throw Error('wait for the new source to load');
    now += 18000;
    if (tv('source') !== null) throw Error('finish the search before the poster hides');
    reselect('slow-page', NaN);
    if (!tv('source').pending) throw Error('wait for the page to load its playlist');
    now += 20000;
    if (!tv('source').pending) throw Error('keep waiting while the page loads its playlist');
    video.duration = 60;
    manifest('https://cdn.example/slow-page.m3u8', 60);
    if ((await resolve()).url !== 'https://cdn.example/slow-page.m3u8') throw Error('slow page playlist');
    reselect('dead-page', NaN);
    tv('source');
    now += 30000;
    if (tv('source') !== null) throw Error('give up on a page that never loads');
    // The viewer leaves during a search and tries again after a while.
    reselect('interrupted', NaN);
    if (!tv('source', true).pending) throw Error('start a search');
    now += 60000;
    video.duration = 60;
    manifest('https://cdn.example/interrupted.m3u8', 60);
    if (!tv('source', true).pending) throw Error('an interrupted search must not limit the next one');
    await settle();
    const reopened = tv('source', false);
    if (reopened.url !== 'https://cdn.example/interrupted.m3u8') throw Error('finish the new search');
    if (JSON.stringify(reopened.episode) !== JSON.stringify(tv('status').episodeChoices))
        throw Error('name the episode of the address');
    qualities = ['1080p Premium'];
    if (tv('source') !== 'blocked') throw Error('no address for paid only');
    qualities = [];
    video.src = 'data:video/mp4;base64,AA';
    if (!tv('source').pending) throw Error('wait for an address to appear');
    now += 10000;
    if (tv('source') !== null) throw Error('unsupported address');
    document.querySelector = () => null;
    if (tv('source') !== null) throw Error('no address in an embedded player');
    document.querySelector = query;
    video.readyState = 4;
    video.currentTime = 0;
    if (tv('play', 25).position !== 25 || video.paused) throw Error('continue in the site player');
    tv('page');
    if (mode || !centered) throw Error('pointer fallback');
    checkRestore();
}
// Returns to saved options on a page that loads episodes a while after each choice.
function checkRestore() {
    const option = (label, dataset, active) => ({
        textContent: label, dataset, active,
        matches: () => false, closest: () => null, querySelector: () => null, click() { this.pick(); },
        classList: {add() {}, remove() {}, contains(name) { return name === 'active' && this.owner.active; }}
    });
    let site;
    function build(saved, late) {
        const make = (label, dataset, active, pick) => {
            const item = option(label, dataset, active);
            item.classList.owner = item;
            item.pick = pick;
            return item;
        };
        const mark = (list, item) => list.forEach(other => { other.active = other === item; });
        site = {clicks: [], pending: null};
        const load = (season, episode) => {
            seasons = [1, 2].map(n => make(n + ' сезон', {tab_id: String(n)}, n === season, function () {
                site.clicks.push('s' + n);
                mark(seasons, this);
                list(n, 1);
                video.src = 'season-' + n;
            }));
            list(season, episode);
        };
        const list = (season, active) => {
            episodes = [1, 2, 3].map(n => make(n + ' серия', {season_id: String(season), episode_id: String(n)},
                n === active, function () {
                    site.clicks.push('e' + n);
                    mark(episodes, this);
                    video.src = 'video-' + season + '-' + n;
                }));
        };
        // Two tracks share a name and differ only in their attributes.
        tracks = ['10', '20'].map((id, i) => make('Дубляж', {translator_id: id, director: '0'}, i === 0, function () {
            site.clicks.push('a' + id);
            mark(tracks, this);
            site.pending = {at: now + late, run() { load(1, 1); video.src = 'track-' + id; }};
        }));
        load(1, 1);
        Object.defineProperty(video, 'currentSrc', {configurable: true, get() { return this.src; }});
        Object.assign(video, {src: 'first', currentTime: 0, duration: 60, paused: true, readyState: 4, seeking: false, error: null});
        qualities = [];
        delete window.rezkaTV;
        window.rezkaRestore = saved && {keys: saved, position: 40};
        install();
    }
    function run(seconds, ready) {
        for (let t = 0; t < seconds * 1000; t += 250, now += 250) {
            if (site.pending && now >= site.pending.at) {
                const run = site.pending.run;
                site.pending = null;
                run();
            }
            const state = window.rezkaTV('status');
            if (ready ? state.ready : !state.restoring) return true;
        }
        return false;
    }
    build(['20///0', '2', '3/2'], 3000);
    const first = window.rezkaTV('status');
    if (first.ready || !first.blocked || !first.restoring || window.rezkaTV('play') !== 'blocked')
        throw Error('wait while restoring');
    video.paused = false;
    if (!run(20)) throw Error('restore must finish');
    if (window.rezkaTV('status').keys.join() !== '20///0,2,3/2' || video.src !== 'video-2-3' ||
        site.clicks.join() !== 'a20,s2,e3') throw Error('restore audio, season and episode: ' + site.clicks);
    if (!run(2, true) || video.currentTime !== 40 || !video.paused) throw Error('saved position');

    build(['10///0', '1', '1/1'], 0);
    if (window.rezkaTV('status').restoring || site.clicks.length || !run(2, true) ||
        video.currentTime !== 40) throw Error('saved options already selected');

    build(['99///0', '7', '3/7'], 0);
    if (!run(60) || site.clicks.length || !run(2, true) ||
        video.currentTime !== 0) throw Error('keep the site selection when saved options are gone');

    // The page is still loading when the script starts, so its options can come later.
    build(['10///0', '1', '2/1'], 0);
    const loadedEpisodes = episodes;
    delete window.rezkaTV;
    episodes = [];
    document.readyState = 'interactive';
    install();
    if (run(2)) throw Error('wait for options of a loading page');
    episodes = loadedEpisodes;
    if (!run(20) || site.clicks.join() !== 'e2') throw Error('restore once the options appear');
    document.readyState = 'complete';

    build(['20///0', '2', '3/2'], 3000);
    if (!window.rezkaTV('pick', 0, 0) || window.rezkaTV('status').restoring)
        throw Error('a choice by the viewer stops restoring');

    // The app's own player doesn't wait for the page's video, but the site still resets the episode.
    for (const late of [0, 3000]) {
        build(null, late);
        window.rezkaTV('pick', 1, 1);
        window.rezkaTV('pick', 2, 2);
        site.clicks = [];
        if (!window.rezkaTV('pick', 0, 1, true)) throw Error('change the track');
        if (window.rezkaTV('status', ['2', '3'], null, true).ready) throw Error('wait for the new track');
        if (!run(20)) throw Error('the track change must finish');
        const state = window.rezkaTV('status', ['2', '3'], null, true);
        if (!state.ready || state.keys.join() !== '20///0,2,3/2' || video.src !== 'video-2-3')
            throw Error('keep the episode with another track: ' + site.clicks);
    }

    build(null, 0);
    if (window.rezkaTV('status').restoring) throw Error('nothing saved');
    window.rezkaTV('pick', 2, 1);
    video.src = 'video-1-2';
    video.currentTime = 8;
    const state = window.rezkaTV('progress');
    if (state.position !== 8 || state.duration !== 60 || state.keys.join() !== '10///0,1,2/1') throw Error('progress');
}
