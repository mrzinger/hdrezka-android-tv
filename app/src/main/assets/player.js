(function () {
    if (typeof window.rezkaTV === 'function') return;
    const paid = '[data-premium="1"], .premium, [class*="__premium"], [class*="-premium"], ' +
        '[title*="Premium" i], [title*="Премиум"], [title*="Преміум"], a[href*="/premium"]';
    const style = document.createElement('style');
    style.textContent = paid + '{display:none!important}' + `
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
        }`;
    document.head.appendChild(style);

    function stage() {
        return document.querySelector('#cdnplayer') || document.querySelector('#player') ||
            document.querySelector('.b-player') || document.querySelector('video');
    }
    const selectors = [
        '#translators-list [data-translator_id], .b-translator__item',
        '#simple-seasons-tabs li, .b-simple_season__item',
        '#simple-episodes-tabs .b-simple_episodes__list.active li, .b-simple_episodes__list.active [data-episode_id]'
    ];
    function options(group) {
        let nodes = Array.from(document.querySelectorAll(selectors[group]));
        if (group === 2 && !nodes.length)
            nodes = Array.from(document.querySelectorAll('.b-simple_episode__item')).filter(n => n.offsetWidth);
        return nodes.filter(n => n.textContent.trim() && !n.matches(paid) && !n.querySelector(paid) &&
            !/premium|премиум|преміум/i.test(n.textContent)).slice(0, 500);
    }
    let previous;
    window.rezkaTV = function (action, group, index) {
        const box = stage();
        if (previous && previous !== box) previous.classList.remove('tv-stage');
        previous = box;
        if (box) box.classList.add('tv-stage');
        document.documentElement.classList.toggle('tv-mode', action !== 'page');
        if (action === 'page') {
            if (box) box.scrollIntoView({block:'center'});
            return;
        }
        if (action === 'list') return options(group).map(n =>
            (n.classList.contains('active') ? '✓  ' : '') + n.textContent.trim().slice(0,100));
        if (action === 'pick') {
            const item = options(group)[index];
            if (item) item.click();
            return !!item;
        }
        const video = box && (box.matches('video') ? box : box.querySelector('video'));
        if (action === 'status') return {
            ready: !!box, groups: selectors.map((_, i) => options(i).length),
            playing: !!video && !video.paused,
            position: video ? video.currentTime : 0,
            duration: video && Number.isFinite(video.duration) ? video.duration : 0
        };
        if (!video) return false;
        if (action === 'seek') {
            if (!Number.isFinite(video.duration)) return false;
            video.currentTime = Math.max(0, Math.min(video.duration, video.currentTime + group));
        } else if (action === 'pause' || (action === 'toggle' && !video.paused)) {
            video.pause();
        } else if (video.currentSrc || video.src) {
            video.play().catch(() => {});
        } else return false;
        return true;
    };
    window.rezkaTV('status');
})();
