function catalog(doc, origin) {
    const cards = doc.querySelectorAll('.b-content__inline_item');
    if (!cards.length && doc.body) {
        const text = doc.body.innerText || '';
        if (doc.querySelector('#anubis_challenge, #anubis-challenge') ||
            /\bAnubis\b/i.test(text + ' ' + (doc.title || ''))) {
            const denied = /доступ запрещ[её]н|access denied|доступ заборонено/i.test(text);
            return {items: [], next: '', count: 0, gate: denied ? 'denied' : /oh no!|о нет!/i.test(text) ? 'error' : 'checking'};
        }
    }
    const items = [];
    const seen = new Set();
    function url(value, local) {
        if (!value) return '';
        try {
            const link = new URL(value, origin);
            if (link.protocol !== 'https:' || (local && link.origin !== origin)) return '';
            return link.href;
        } catch (_) { return ''; }
    }
    for (const card of cards) {
        if (/premium|премиум|преміум/i.test(card.className + ' ' + card.textContent) ||
            card.querySelector('[class*="premium" i], [title*="premium" i], [title*="премиум"], [data-premium="1"]') ||
            card.getAttribute('data-premium') === '1') continue;
        const anchor = card.querySelector('.b-content__inline_item-link a');
        if (!anchor) continue;
        const href = url(anchor.getAttribute('href') || card.getAttribute('data-url'), true);
        const title = anchor.textContent.trim();
        if (!href || !title || seen.has(href)) continue;
        seen.add(href);
        const img = card.querySelector('img');
        const info = card.querySelector('.b-content__inline_item-link div');
        items.push({
            title, href,
            info: info ? info.textContent.trim() : '',
            image: img ? url(img.getAttribute('data-src') || img.getAttribute('src'), false) : ''
        });
        if (items.length >= 100) break;
    }
    const next = doc.querySelector('a[rel="next"], .b-navigation__next a, a.b-navigation__next, .b-navigation a.next');
    return {items, next: next ? url(next.getAttribute('href'), true) : '', count: cards.length};
}
