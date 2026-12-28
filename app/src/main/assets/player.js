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
    const selectors = [
        '.b-translator__item',
        '#simple-seasons-tabs li, .b-simple_season__item',
        '#simple-episodes-tabs .b-simple_episodes__list.active li, .b-simple_episodes__list.active [data-episode_id]',
        '#cdnplayer [data-quality], #player [data-quality], .b-quality__item, .pjs-quality-item'
    ];
    const QUALITY = 3;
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
            return {label, locked, active: n.classList.contains('active') || n.classList.contains('selected'),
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
    function episodeLabel(groups) {
        const season = groups[1].find(item => item.active);
        const episode = groups[2].find(item => item.active);
        if (!season || !episode) return '';
        const value = item => item.label.replace(/сезон|серия/gi, '').trim().slice(0, 60);
        return 'Сезон ' + value(season) + ' · Серия ' + value(episode);
    }
    function resolution(item) {
        const match = item.label.match(/(\d{3,4})\s*[pр]/i) || item.label.match(/^(\d{3,4})$/);
        if (match) return Number(match[1]);
        return /4k/i.test(item.label) ? 2160 : 0;
    }
    let preferred, lastChoice;
    const switching = [];
    // The site can briefly keep the paid translation's qualities after a free one is selected.
    const PAID_GRACE = 5000;
    let paidSince = null;
    // Returns whether playback may start. A false result can also mean a free option is still loading.
    function prepare() {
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
                target.pick();
                lastChoice = change;
            } catch (_) { /* Retry on the next check. */ }
        }
        return locked ? 'switching' : 'ready';
    }
    let previous, picture;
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
            duration: Number.isFinite(video.duration) ? video.duration : 0
        };
    }
    function hasFrame(video) {
        return !!video && !video.paused && video.readyState >= 3 &&
            video.videoWidth > 0 && video.currentTime > 0;
    }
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
            if (!prepare()) event.target.pause();
        }
    }, true);
    window.rezkaTV = function (action, group, index) {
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
            return video ? playback(video) : null;
        }
        if (action === 'hasFrame') {
            const video = selectVideo(box);
            return video ? hasFrame(video) : null;
        }
        if (previous && previous !== box) previous.classList.remove('tv-stage');
        previous = box;
        if (box) box.classList.add('tv-stage');
        document.documentElement.classList.toggle('tv-mode', action !== 'page');
        if (action === 'page') {
            displayVideo(null);
            if (box) box.scrollIntoView({block:'center'});
            return;
        }
        if (action === 'list') return options(group).map(n =>
            (n.active ? '✓  ' : '') + n.label.slice(0,100));
        if (action === 'pick') {
            const item = options(group)[index];
            if (item) {
                try { item.pick(); } catch (_) { return false; }
                if (group === QUALITY) preferred = item.label;
                lastChoice = null;
            }
            return !!item;
        }
        const video = selectVideo(box);
        if (video && !video.paused) displayVideo(video);
        if (picture && !picture.isConnected) displayVideo(null);
        const blocked = (action === 'status' || action === 'play' ||
            (action === 'toggle' && (!video || video.paused))) && !prepare();
        if (action === 'status') {
            const groups = selectors.map((_, i) => options(i));
            const region = regionBlocked(box, video);
            return {
                ready: !!box && !blocked && !region, blocked, paidOnly: paidOnly(), regionBlocked: region,
                groups: groups.map(items => items.length),
                episodeLabel: blocked ? '' : episodeLabel(groups),
                hasFrame: hasFrame(video),
                playing: !!video && !video.paused,
                bufferedUntil: bufferedUntil(video),
                position: video ? video.currentTime : 0,
                duration: video && Number.isFinite(video.duration) ? video.duration : 0
            };
        }
        if (blocked) return 'blocked';
        if (!video) return false;
        if (action === 'seek') {
            if (!Number.isFinite(video.duration) || video.duration <= 0) return false;
            video.currentTime = Math.max(0, Math.min(video.duration, video.currentTime + group));
        } else if (action === 'pause' || (action === 'toggle' && !video.paused)) {
            video.pause();
        } else if (video.currentSrc || video.src) {
            video.play().catch(() => {});
        } else return false;
        return playback(video);
    };
    window.rezkaTV('status');
})();
