(function () {
    if (typeof window.rezkaTV === 'function') return;
    const paid = '.b-prem_translator, [class*="b-prem_"], .pjs-prem-quality, img[src*="prem-icon"], ' +
        '[data-premium="true" i], [data-is-premium="1"], [data-is_premium="1"], [data-paid="1"], ' +
        '[class*="premium" i], [aria-label*="premium" i], [title*="подписк"], ' +
        '[data-premium="1"], [title*="Premium" i], [title*="Премиум"], [title*="Преміум"], a[href*="/premium"]';
    const style = document.createElement('style');
    style.textContent = paid + ', .tv-paid{display:none!important}' + `
        html.tv-mode,html.tv-mode body {overflow:hidden!important;background:#000!important}
        html.tv-mode body * {visibility:hidden!important}
        html.tv-mode .tv-stage,html.tv-mode .tv-stage * {visibility:visible!important}
        html.tv-mode .tv-stage {
            position:fixed!important; inset:0!important; top:0!important; left:0!important;
            margin:0!important; padding:0!important; width:100vw!important; height:100vh!important;
            max-width:none!important; max-height:none!important; z-index:2147483646!important;
            background:#000!important; transform:none!important
        }
        html.tv-mode .tv-stage iframe,html.tv-mode .tv-stage video {
            width:100%!important; height:100%!important; object-fit:contain!important
        }
        html.tv-mode .tv-ancestor {
            transform:none!important; filter:none!important; perspective:none!important;
            contain:none!important; will-change:auto!important; clip-path:none!important;
            overflow:visible!important; opacity:1!important; isolation:auto!important
        }
        html.tv-mode video.tv-picture {
            display:block!important; visibility:visible!important; position:fixed!important;
            top:0!important; left:0!important; width:100vw!important; height:100vh!important;
            max-height:none!important; max-width:none!important; margin:0!important;
            transform:none!important; object-fit:contain!important; opacity:1!important;
            z-index:2147483647!important; background:#000!important
        }
        html.tv-mode canvas.tv-still {
            visibility:visible!important; position:fixed!important; top:0!important; left:0!important;
            width:100vw!important; height:100vh!important; object-fit:contain!important;
            z-index:2147483647!important; background:#000!important
        }`;
    document.head.appendChild(style);

    function stage() {
        return document.querySelector('#cdnplayer') || document.querySelector('#player') ||
            document.querySelector('.b-player') || document.querySelector('video');
    }
    // The site keeps its player box on a region-blocked title and puts this message inside it.
    function regionBlocked(box, video) {
        return !!box && !video &&
            /видео\s+не\s*доступно\s+в\s+вашем\s+регионе/i.test(box.innerText || '');
    }
    // A completed document can still contain a placeholder instead of an embedded player.
    function missingPlayer(box) {
        return !!box && /плеер\s+не\s+найден/i.test(box.innerText || '');
    }
    const selectors = [
        '.b-translator__item',
        '#simple-seasons-tabs li, .b-simple_season__item',
        '#simple-episodes-tabs .b-simple_episodes__list.active li, .b-simple_episodes__list.active [data-episode_id]',
        '#cdnplayer [data-quality], #player [data-quality], .b-quality__item, .pjs-quality-item'
    ];
    const QUALITY = 3;
    // Attributes that tell options apart. Two audio tracks can share a name.
    const identity = [['translator_id', 'camrip', 'ads', 'director'], ['tab_id'], ['episode_id', 'season_id'], []];
    function optionKey(group, node, label) {
        const data = node.dataset || {};
        const names = identity[group];
        return data[names[0]] ? names.map(name => data[name] || '').join('/') : label.replace(/\s+/g, ' ');
    }
    const paidLabel = /premium|премиум|преміум|подписк|підписк|pjs-prem-|prem-icon/i;
    function pageOptions(group) {
        let nodes = Array.from(document.querySelectorAll(selectors[group]));
        // The site also renders a duplicate list of .b-translator__items without active state.
        if (group === 0 && !nodes.length)
            nodes = Array.from(document.querySelectorAll('#translators-list [data-translator_id]'));
        if (group === 2 && !nodes.length)
            nodes = Array.from(document.querySelectorAll('.b-simple_episode__item')).filter(n => n.offsetWidth);
        return nodes.map(n => {
            const label = n.textContent.trim();
            const locked = !!n.closest(paid) || !!n.querySelector(paid) || paidLabel.test(label);
            if (locked) n.classList.add('tv-paid');
            else n.classList.remove('tv-paid');
            return {label, locked, key: optionKey(group, n, label), active: n.classList.contains('active') || n.classList.contains('selected'),
                node: n, pick: () => n.click()};
        });
    }

    function qualities() {
        const player = window.CDNPlayer || window.cdnPlayer || window.player;
        if (player && typeof player.api === 'function') {
            try {
                const values = player.api('qualities');
                const names = typeof values === 'string' ? values.split(',') : values;
                if (Array.isArray(names) && names.length) {
                    const current = player.api('quality');
                    // Keep the original PlayerJS index even when a paid tier is removed.
                    return names.map((value, i) => {
                        const raw = typeof value === 'object' && value
                            ? String(value.label || value.name || '') : String(value || '');
                        const label = raw.replace(/<[^>]*>/g, '').trim();
                        return {label, locked: paidLabel.test(raw) || !!(value && /^(1|true)$/i.test(value.premium)),
                            active: current === i || current === raw || current === label,
                            pick: () => player.api('quality', i)};
                    });
                }
            } catch (_) { /* The player may still be initializing. */ }
        }
        return pageOptions(QUALITY);
    }

    function free(items) {
        return items.filter(item => item.label && !item.locked).slice(0, 500);
    }
    function options(group) {
        return free(group === QUALITY ? qualities() : pageOptions(group));
    }
    // Names the selected audio, season and episode. A name is empty when the site marks none.
    function selection(groups) {
        return groups.slice(0, QUALITY).map((items, group) => {
            const item = items.find(item => item.active);
            if (!item) return '';
            const name = group === 0 ? item.label : item.label.replace(/сезон|серия/gi, '');
            return name.replace(/\s+/g, ' ').trim().slice(0, 60);
        });
    }
    function episodeLabel(selected) {
        const [, season, episode] = selected;
        return season && episode ? 'Сезон ' + season + ' · Серия ' + episode : '';
    }
    function episodeChoices(selected) {
        return episodeLabel(selected) ? selected.slice(1) : null;
    }
    // A translation may navigate to a new page with season 1 selected. Restore one
    // menu at a time because changing the season replaces the episode list.
    function restoreEpisode(groups, choices) {
        if (!Array.isArray(choices)) return false;
        for (let i = 1; i <= 2; i++) {
            const index = groups[i].findIndex(item => item.label.replace(/сезон|серия/gi, '').trim() === choices[i - 1]);
            if (index < 0) return false;
            if (!groups[i][index].active) return window.rezkaTV('pick', i, index);
        }
        return false;
    }
    // PlayerJS can reload the source on the first play after a switch, even
    // after a successful paused seek. Protect the checkpoint until time advances.
    let checkpoint = null;
    function protectPosition(event) {
        if (!checkpoint) return;
        const video = event.target;
        if (video !== checkpoint.video || video.seeking || video.readyState < 1) return;
        if (video.ended || video.currentTime >= checkpoint.target + 1) checkpoint = null;
        else if (video.currentTime < checkpoint.target - 0.2) {
            if (++checkpoint.retries > 3) checkpoint = null;
            else video.currentTime = checkpoint.target;
        }
    }
    for (const event of ['loadedmetadata', 'seeked', 'timeupdate', 'playing'])
        document.addEventListener(event, protectPosition, true);

    // The site's player interrupts the film for a break in a separate video, then can reload the
    // film from the start and play it. Keep the position and pause the viewer asked for meanwhile.
    let film = null;
    function follow(video) {
        if (!film || (film.video !== video && !interrupted(video))) film = {video, duration: 0, held: false};
        if (Number.isFinite(film.video.duration)) film.duration = film.video.duration;
        return film;
    }
    function interrupted(video) {
        if (!film || film.video === video || !film.video.isConnected || !film.video.paused || film.video.ended)
            return false;
        // A paused pre-roll can remain connected when the longer main feature starts.
        return !(Number.isFinite(video.duration) && video.duration > film.duration);
    }
    function keepPaused(event) {
        if (film && film.held && event.target === film.video && !film.video.paused) film.video.pause();
    }
    for (const event of ['play', 'playing']) document.addEventListener(event, keepPaused, true);
    // During a break, the time belongs to the film, not to the video that interrupts it.
    function report(video) {
        const state = playback(video);
        if (interrupted(video)) Object.assign(state, {position: film.video.currentTime, duration: film.duration});
        return state;
    }
    function seek(video, offset) {
        const {video: target, duration: known} = follow(video);
        const loaded = target.readyState >= 1;
        const duration = loaded ? target.duration : known;
        if (!Number.isFinite(duration) || duration <= 0) return false;
        // A new source starts at the checkpoint once it loads.
        if (!loaded && (!checkpoint || checkpoint.video !== target)) return false;
        const from = loaded ? target.currentTime : checkpoint.target;
        const position = Math.max(0, Math.min(duration, from + offset));
        checkpoint = {video: target, target: position, retries: 0};
        if (loaded) target.currentTime = position;
        // During a break, the film is paused even though the viewer is watching.
        return Object.assign(playback(target), {paused: video.paused, position, duration});
    }

    function restorePosition(video, saved) {
        if (!saved || !Number.isFinite(saved.position)) return true;
        if (video.seeking) return false;
        const end = Number.isFinite(video.duration) ? Math.max(0, video.duration - 0.1) : saved.position;
        const target = Math.min(saved.position, end);
        if (Math.abs(video.currentTime - target) > 0.2) {
            video.pause();
            video.currentTime = target;
            return false;
        }
        checkpoint = {video, target, retries: 0};
        if (saved.paused && !video.paused) video.pause();
        follow(video).held = !!saved.paused;
        if (!saved.paused && video.paused) video.play().catch(() => {});
        return true;
    }
    function resolution(item) {
        const match = item.label.match(/(\d{3,4})\s*[pр]/i) || item.label.match(/^(\d{3,4})$/);
        if (match) return Number(match[1]);
        return /4k/i.test(item.label) ? 2160 : 0;
    }
    // The app can play the stream itself. It needs the address behind the selected video: a direct
    // one on the element, or for a blob the playlist that a script requested for it.
    let appPlays = false, waiting = null, resolved = null, search = null;
    const SOURCE_TIMEOUT = 10000;
    // When the site last asked for the episodes or stream of a choice.
    let requested = -1;
    // The site's server can stall a playlist for many seconds. Its own player would wait just as long.
    // This also limits the whole search, which must end before PlayerActivity hides the poster at 30 s.
    const LOAD_TIMEOUT = 25000;
    // How long to wait for the length check of the only playlist that can belong to the video.
    const CHECK_TIMEOUT = 1500;
    const playlists = [], lengths = new Map(), checks = new Map();
    if (typeof PerformanceObserver === 'function') {
        new PerformanceObserver(list => list.getEntries().forEach(entry => {
            if (/^https:\/\/[^/]+\/ajax\/get_cdn/i.test(entry.name)) requested = entry.startTime;
            if (!/^https:[^?#]*\.m3u8([?#]|$)/i.test(entry.name)) return;
            // A direct <video> request can precede a scripted blob for the same episode.
            // Direct sources use video.src. Only script requests can supply the blob.
            if (entry.initiatorType !== 'xmlhttprequest' && entry.initiatorType !== 'fetch') return;
            playlists.push({url: entry.name, time: entry.startTime});
            if (playlists.length > 50) playlists.shift();
        })).observe({type: 'resource', buffered: true});
    }
    function mediaSrc(video) {
        return video && (video.src || video.currentSrc) || '';
    }
    function address(video) {
        const src = mediaSrc(video);
        if (/^https:/i.test(src)) return src;
        return resolved && resolved.src === src ? resolved.url : '';
    }
    // The site replaces the video's source some time after an option changes.
    function expectSource() {
        const video = selectVideo(stage());
        waiting = {src: mediaSrc(video), address: address(video), since: performance.now()};
        search = null;
    }
    // Returns a playlist's length in seconds, undefined while it loads, or NaN if it can't be read.
    function playlistLength(url) {
        if (!lengths.has(url)) {
            lengths.set(url, undefined);
            checks.set(url, Date.now());
            window.fetch(url, {credentials: 'omit'}).then(r => r.ok ? r.text() : Promise.reject()).then(text => {
                const parts = text.match(/^#EXTINF:[\d.]+/gm) || [];
                lengths.set(url, parts.reduce((sum, part) => sum + Number(part.slice(8)), 0));
            }).catch(() => lengths.set(url, NaN));
        }
        return lengths.get(url);
    }
    // Names what the search waits for. Each step has its own time limit.
    function searchStep(video) {
        const src = mediaSrc(video);
        if (waiting && src === waiting.src) return 'switch';
        return /^blob:/i.test(src) && !(video.duration > 0) ? 'load' : 'match';
    }
    // Returns the address, '' while it is not known yet, or null when several playlists fit the video.
    function findSource(video) {
        const src = mediaSrc(video);
        if (waiting && src === waiting.src) return '';
        if (!/^blob:/i.test(src)) return address(video);
        if (!waiting && address(video)) return address(video);
        if (!Number.isFinite(video.duration) || video.duration <= 0) return '';
        // Other playlists on the page, such as the previous episode's, don't belong to this video.
        const urls = new Set(playlists.filter(item => !waiting ||
            (item.time >= waiting.since && item.url !== waiting.address)).map(item => item.url));
        const found = Array.from(urls).map(url => ({url, length: playlistLength(url)}));
        const matches = found.filter(item => item.length > 0 && Math.abs(item.length - video.duration) <= 1);
        if (matches.length > 1) return null;
        const unchecked = found.filter(item => item.length === undefined);
        if (matches.length) return unchecked.length ? '' : matches[0].url;
        // The video has loaded, so the only playlist seen is its own even if the check stalls or fails.
        const only = found.length === 1 && !(found[0].length >= 0) ? found[0].url : '';
        return only && Date.now() - checks.get(only) >= CHECK_TIMEOUT ? only : '';
    }
    // The app stops asking when the viewer leaves, so its first request starts a new search.
    function source(video, first) {
        if (first) search = null;
        if (!prepare()) return 'blocked';
        if (!video) return null;
        const step = searchStep(video);
        const now = Date.now();
        if (!search) search = {step, since: now, began: now};
        else if (search.step !== step) Object.assign(search, {step, since: now});
        const url = step === 'load' && video.error ? null : findSource(video);
        if (url === '' && now - search.began < LOAD_TIMEOUT &&
            (step === 'load' || now - search.since < SOURCE_TIMEOUT)) return {pending: true};
        waiting = search = null;
        if (!url) return null;
        resolved = {src: mediaSrc(video), url};
        appPlays = true;
        if (!video.paused) video.pause();
        return {url, episode: episodeChoices(selection(selectors.map((_, i) => options(i))))};
    }
    // The app sets the place to return to before it installs this script. The site can load episodes
    // and streams after each choice, so later choices wait and are checked again.
    const PICK_TIMEOUT = 8000, SEASON_WAIT = 1500, STABLE = 700;
    let restore = null, resume = null;
    if (window.rezkaRestore) {
        const {keys, position} = window.rezkaRestore;
        restore = {saved: keys, position, keys: keys.slice(), tries: [0, 0, 0], group: -1, node: null,
            waited: 0, stable: 0, src: '', from: '', since: 0, time: performance.now()};
    }
    function activeKeys() {
        return [0, 1, 2].map(group => {
            const item = pageOptions(group).find(item => item.active);
            return item ? item.key : '';
        });
    }
    // Moves towards the saved options and returns whether it is still working.
    function restoreSaved() {
        if (!restore) return false;
        const now = performance.now();
        // Time spent away from the title screen does not count.
        const elapsed = Math.min(now - restore.time, 1000);
        restore.time = now;
        restore.waited += elapsed;
        const video = selectVideo(stage());
        const src = mediaSrc(video);
        restore.stable = src === restore.src ? restore.stable + elapsed : 0;
        restore.src = src;
        const loaded = restore.group < 0 || restore.waited >= PICK_TIMEOUT ||
            ((src !== restore.from || requested >= restore.since) && restore.stable >= STABLE);
        if (restore.group === 0 && !loaded) return true;
        const active = activeKeys();
        const group = restore.keys.findIndex((key, i) => key && key !== active[i]);
        if (group < 0) {
            if (!loaded) return true;
            // The position belongs to the saved episode only.
            if (restore.position > 0 && restore.saved[1] === active[1] && restore.saved[2] === active[2])
                resume = {position: restore.position, paused: true};
            restore = null;
            return false;
        }
        if (restore.group === 1 && group === 2 && !loaded && restore.waited < SEASON_WAIT) return true;
        const item = free(pageOptions(group)).find(item => item.key === restore.keys[group]);
        // The script can run before the site has added its options.
        const listed = loaded && (document.readyState !== 'loading' && document.readyState !== 'interactive' ||
            restore.waited >= PICK_TIMEOUT);
        if (item ? item.node === restore.node && !loaded : !listed) return true;
        if (!item || restore.tries[group] >= 2) {
            // An episode number means nothing without its season.
            restore.keys[group] = '';
            if (group === 1) restore.keys[2] = '';
            pending = null;
            return true;
        }
        restore.tries[group]++;
        Object.assign(restore, {group, node: item.node, waited: 0, stable: 0, from: src, since: now});
        expectSource();
        pending = video ? {group, label: item.label, video, source: video.currentSrc} : null;
        item.pick();
        return true;
    }
    let preferred, lastChoice;
    const switching = [];
    // The site can briefly keep the paid translation's qualities after a free one is selected.
    const PAID_GRACE = 5000;
    let paidSince = null;
    // Returns whether playback may start. A false result can also mean a free option is still loading.
    function prepare() {
        if (restoreSaved()) return false;
        const state = selectFree();
        if (state !== 'paid') paidSince = null;
        else if (paidSince === null) paidSince = Date.now();
        return state === 'ready';
    }
    function paidOnly() {
        return paidSince !== null && Date.now() - paidSince >= PAID_GRACE;
    }
    function selectFree() {
        for (let group = 0; group < QUALITY; group++) {
            const items = pageOptions(group);
            if (!items.some(item => item.locked)) {
                switching[group] = null;
                continue;
            }
            const available = free(items);
            if (!available.length) return 'paid';
            if (!available.some(item => item.active)) {
                // A translation change can asynchronously replace seasons, episodes and qualities.
                if (switching[group] !== available[0].node) {
                    switching[group] = available[0].node;
                    expectSource();
                    available[0].pick();
                }
                return 'switching';
            }
            switching[group] = null;
        }
        const items = qualities();
        const available = free(items);
        const locked = items.some(item => item.locked && item.active);
        if (!available.length) {
            lastChoice = null;
            return items.some(item => item.locked) ? 'paid' : 'ready';
        }
        const ranked = available.filter(resolution).sort((a, b) => resolution(b) - resolution(a));
        const target = available.find(item => item.label === preferred) ||
            ranked.find(item => /^1080\s*[pр]?$/i.test(item.label)) ||
            ranked.find(item => resolution(item) === 1080) || ranked[0] || (locked && available[0]);
        const current = items.find(item => item.active);
        const change = target && JSON.stringify([current && current.label, target.label]);
        if (!target || target.active) lastChoice = null;
        else if (lastChoice !== change) {
            try {
                expectSource();
                target.pick();
                lastChoice = change;
            } catch (_) { /* Retry on the next check. */ }
        }
        return locked ? 'switching' : 'ready';
    }
    let previous, picture, pending;
    // The site can mark a choice active while the old video still has playable frames.
    document.addEventListener('loadstart', event => {
        if (pending && event.target === pending.video) pending.reloaded = true;
    }, true);

    function selectionReady(video, groups) {
        if (!pending) return true;
        const {group, label, source, reloaded} = pending;
        if (video === pending.video && !reloaded && video.currentSrc === source) return false;
        if (!groups[group].some(item => item.active && item.label === label)) return false;
        pending = null;
        return true;
    }

    function selectVideo(box) {
        if (!box || box.matches('video')) return box;
        const videos = Array.from(box.querySelectorAll('video'));
        return videos.find(v => !v.paused && !v.ended) ||
            videos.find(v => v === picture) || videos.find(v => v.currentSrc || v.src) || videos[0];
    }
    function bufferedUntil(video) {
        const ranges = video && video.buffered;
        if (!ranges) return 0;
        const time = video.currentTime;
        for (let i = 0; i < ranges.length; i++) {
            if (ranges.start(i) <= time && time < ranges.end(i)) return ranges.end(i);
        }
        return 0;
    }
    // Chromium resumes a stalled video with at most about three seconds loaded ahead, often less.
    const RESUME_SECONDS = 3;
    function playback(video) {
        const until = bufferedUntil(video);
        return {
            paused: video.paused,
            buffering: !video.paused && !video.ended && !video.error && video.readyState < 3,
            bufferedUntil: until,
            bufferingPercent: Math.round(100 *
                Math.max(0, Math.min(1, (until - video.currentTime) / RESUME_SECONDS))),
            position: video.currentTime,
            duration: Number.isFinite(video.duration) ? video.duration : 0,
            width: video.videoWidth || 0,
            height: video.videoHeight || 0,
            dropped: video.getVideoPlaybackQuality ? video.getVideoPlaybackQuality().droppedVideoFrames : 0
        };
    }
    function hasFrame(video) {
        return !!video && !video.paused && video.readyState >= 3 &&
            video.videoWidth > 0 && video.currentTime > 0;
    }
    // The app covers the player with the last frame while another audio track or quality loads.
    let still = null;
    function dropStill() {
        if (still) still.canvas.remove();
        still = null;
    }
    // Returns the frame as an image. The browser doesn't let scripts read a video from another
    // site, so that frame stays on top of the page instead, and null is returned.
    function captureFrame(video) {
        dropStill();
        if (!video || video.readyState < 2 || !video.videoWidth) return null;
        const canvas = document.createElement('canvas');
        const scale = Math.min(1, 1920 / video.videoWidth);
        canvas.width = Math.round(video.videoWidth * scale);
        canvas.height = Math.round(video.videoHeight * scale);
        canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height);
        try { return canvas.toDataURL('image/jpeg', 0.9); } catch (_) {
            canvas.className = 'tv-still';
            document.body.appendChild(canvas);
            still = {canvas, picked: false};
            return null;
        }
    }
    document.addEventListener('timeupdate', event => {
        if (still && still.picked && !pending && event.target === selectVideo(stage()) && hasFrame(event.target))
            dropStill();
    }, true);
    function displayVideo(video) {
        if (picture === video) return;
        if (picture) picture.classList.remove('tv-picture');
        document.querySelectorAll('.tv-ancestor').forEach(n => n.classList.remove('tv-ancestor'));
        picture = video;
        if (!video) return;
        video.classList.add('tv-picture');
        for (let node = video.parentElement; node && node !== document.body; node = node.parentElement)
            node.classList.add('tv-ancestor');
    }
    document.addEventListener('playing', event => {
        const box = stage();
        if (document.documentElement.classList.contains('tv-mode') && box &&
            box.contains(event.target) && event.target.matches('video')) {
            displayVideo(event.target);
            if (!prepare() || appPlays) event.target.pause();
        }
    }, true);
    function readDetails(doc) {
        const lines = [];
        const clean = node => node ? node.textContent.replace(/\s+/g, ' ').trim() : '';
        const value = selector => clean(doc.querySelector(selector));
        function add(label, text) {
            if (label && text && lines.length < 60) lines.push(label + ': ' + text.slice(0, 10000));
        }
        function pair(label, cell) {
            const scores = /^рейтинг/i.test(label) ? cell.querySelectorAll('.b-post__info_rates') : [];
            add(label, scores.length ? Array.from(scores, clean).join('\n') : clean(cell));
        }
        const table = doc.querySelector('.b-post__info');
        if (table && table.rows) {
            // The cast spans both columns. Other rows have separate label and value cells.
            for (const row of table.rows) {
                const cells = row.cells;
                if (cells.length >= 2) pair(clean(cells[0]).replace(/\s*:$/, ''), cells[1]);
                else if (cells.length === 1) {
                    const text = clean(cells[0]);
                    const split = text.indexOf(':');
                    if (split > 0) add(text.slice(0, split).trim(), text.slice(split + 1).trim());
                }
            }
        } else {
            // Only recognize known labels outside the site's dedicated metadata table.
            const field = /^(год( выхода| выпуска)?|дата выхода|режисс[её]ры?|рейтинги?|стран[аы]|жанры?|время|длительность|продолжительность|в ролях( акт[её]ры)?|возраст|в качестве|в переводе|из серии|слоган|бюджет)$/i;
            for (const node of doc.querySelectorAll('tr > :first-child, dt, div > :first-child, li > :first-child')) {
                const cell = node.nextElementSibling;
                if (!cell || node.childElementCount > 1 || node.textContent.length > 40) continue;
                const label = clean(node).replace(/\s*:$/, '');
                if (field.test(label)) pair(label, cell);
            }
            const duration = doc.querySelector('meta[property="og:duration"]');
            const seconds = duration && Number(duration.content);
            if (seconds > 0 && Number.isFinite(seconds) && !lines.some(line => /^(время|длительность|продолжительность):/i.test(line)))
                add('Время', Math.round(seconds / 60) + ' мин.');
        }
        const rating = value('.b-post__rating_table [itemprop="average"]');
        const votes = value('.b-post__rating_table [itemprop="votes"]');
        if (rating) add('Рейтинг сайта', rating + (votes ? ' (' + votes + ')' : ''));
        add('Описание', value('.b-post__description_text'));
        return {original: value('.b-post__origtitle').slice(0, 200), lines};
    }

    // Translation pages omit the info table. Read the corresponding title once, without
    // navigating the player or executing any scripts from the downloaded document.
    let fullDetails = null;
    async function loadDetails(url, result) {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 8000);
        try {
            const response = await window.fetch(url, {
                mode: 'same-origin', redirect: 'error', signal: controller.signal
            });
            if (!response.ok) return;
            const template = document.createElement('template');
            template.innerHTML = await response.text();
            if (!template.content.querySelector('.b-post__info')) return;
            const data = readDetails(template.content);
            if (data.original) result.original = data.original;
            if (data.lines.length) result.lines = data.lines;
        } catch (_) {
            // Keep the translation page details on network errors.
        } finally {
            clearTimeout(timeout);
            result.pending = false;
        }
    }

    function details() {
        const location = document.location;
        const match = location && location.pathname.match(/^(\/[^/]+\/[^/]+\/\d+-[^/]+)\/\d+-[^/]+\.html$/);
        if (!match || document.querySelector('.b-post__info') || typeof AbortController === 'undefined')
            return readDetails(document);
        if (!fullDetails || fullDetails.path !== match[1]) {
            const result = readDetails(document);
            result.pending = true;
            fullDetails = {path: match[1], result};
            loadDetails(location.origin + match[1] + '.html', result);
        }
        return fullDetails.result;
    }

    window.rezkaTV = function (action, group, index, nativePlayer, nativeOpen) {
        if (action === 'pick' || action === 'page') checkpoint = film = null;
        if (action === 'details') return details();
        const box = stage();
        if (action === 'volume') {
            const video = selectVideo(box);
            if (!video || !Number.isFinite(group)) return null;
            const current = video.muted ? 0 : Math.round(video.volume * 100);
            const level = Math.max(0, Math.min(100, current + group));
            video.volume = level / 100;
            if (level > 0) video.muted = false;
            return Math.round(video.volume * 100);
        }
        if (action === 'playback') {
            const video = selectVideo(box);
            return video ? report(video) : null;
        }
        if (action === 'progress') {
            const video = selectVideo(box);
            return video ? Object.assign(report(video), {keys: activeKeys()}) : {keys: activeKeys()};
        }
        if (action === 'hasFrame') {
            const video = selectVideo(box);
            return video ? hasFrame(video) : missingPlayer(box) ? false : null;
        }
        if (action === 'frame') return captureFrame(selectVideo(box));
        if (previous && previous !== box) previous.classList.remove('tv-stage');
        previous = box;
        if (box) box.classList.add('tv-stage');
        document.documentElement.classList.toggle('tv-mode', action !== 'page');
        if (action === 'page') {
            appPlays = false;
            restore = resume = null;
            dropStill();
            displayVideo(null);
            if (box) box.scrollIntoView({block:'center'});
            return;
        }
        if (action === 'list') return options(group).map(n =>
            (n.active ? '✓  ' : '') + n.label.slice(0,100));
        if (action === 'pick') {
            const item = options(group)[index];
            if (item) {
                restore = resume = null;
                const video = selectVideo(box);
                const keys = activeKeys();
                // A new track resets the episode after a while. The app's own player doesn't wait
                // for the page's video, so return to the episode here.
                if (nativePlayer && group === 0 && !item.active && keys[2])
                    restore = {saved: keys, position: 0, keys: [item.key, keys[1], keys[2]], tries: [1, 0, 0], group,
                        node: item.node, waited: 0, stable: 0, src: mediaSrc(video), from: mediaSrc(video),
                        since: performance.now(), time: performance.now()};
                if (group === 1 || group === 2) dropStill();
                if (still) still.picked = true;
                if (!item.active) {
                    expectSource();
                    if (video) pending = {group, label: item.label, video, source: video.currentSrc};
                }
                try { item.pick(); } catch (_) { pending = restore = null; return false; }
                if (group === QUALITY) preferred = item.label;
                lastChoice = null;
            }
            return !!item;
        }
        const video = selectVideo(box);
        if (action === 'source') return source(video, group);
        if (video && !video.paused) displayVideo(video);
        if (picture && !picture.isConnected) displayVideo(null);
        const blocked = (action === 'status' || action === 'play' ||
            (action === 'toggle' && (!video || video.paused))) && !prepare();
        if (action === 'status') {
            const groups = selectors.map((_, i) => options(i));
            const selected = selection(groups);
            const region = regionBlocked(box, video);
            // The native player can open a playlist even if WebView cannot decode it.
            if (!nativePlayer && video && !blocked && !video.error && video.readyState < 3 && video.preload !== 'auto')
                video.preload = 'auto';
            // Only opening a stream needs the page player. An open stream has its own controls.
            const playable = !blocked && !region && (nativePlayer ?
                nativeOpen || !!video || (!!box && document.readyState === 'complete' && !missingPlayer(box)) :
                !!video && !video.error && video.readyState >= 3 && selectionReady(video, groups));
            // The app's own player opens at the position itself.
            if (nativePlayer && playable) resume = null;
            const saved = index || resume;
            const episode = episodeChoices(selected);
            const sameEpisode = !group || (episode && episode.every((label, i) => label === group[i]));
            if (saved && video && !video.paused && (!playable || !sameEpisode || saved.paused)) video.pause();
            const restoring = playable && restoreEpisode(groups, group);
            const ready = playable && !restoring && (nativePlayer || !sameEpisode || restorePosition(video, saved));
            if (ready) resume = null;
            const time = video ? report(video) : {position: 0, duration: 0};
            return {
                ready, restoring: restoring || !!restore, keys: activeKeys(), episodeChoices: episode, blocked, paidOnly: paidOnly(), regionBlocked: region,
                mediaError: !!video && !!video.error,
                groups: groups.map(items => items.length), selected,
                episodeLabel: blocked ? '' : episodeLabel(selected),
                hasFrame: hasFrame(video),
                playing: !!video && !video.paused,
                bufferedUntil: bufferedUntil(video),
                position: time.position,
                duration: time.duration
            };
        }
        if (blocked) return 'blocked';
        if (!video) return false;
        if (action === 'seek') {
            return seek(video, group);
        } else if (action === 'pause' || (action === 'toggle' && !video.paused)) {
            follow(video).held = true;
            video.pause();
        } else if (video.currentSrc || video.src) {
            // Continue from where the app's own player stopped.
            const {video: target} = follow(video);
            if (group > 0) {
                checkpoint = {video: target, target: group, retries: 0};
                if (target.readyState >= 1) target.currentTime = group;
            }
            appPlays = false;
            film.held = false;
            video.play().catch(() => {});
        } else return false;
        return report(video);
    };
    window.rezkaTV('status');
})();
