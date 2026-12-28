function catalog(doc, origin, limit = 100) {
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
        if (/premium|премиум|преміум|b-prem[_-]/i.test(card.className + ' ' + card.textContent) ||
            card.querySelector('[class*="b-prem_"], img[src*="prem-icon"], [data-premium="true" i], ' +
                '[class*="premium" i], [title*="premium" i], [title*="премиум"], [data-premium="1"]') ||
            /^(1|true)$/i.test(card.getAttribute('data-premium'))) continue;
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
        if (items.length >= limit) break;
    }
    const next = doc.querySelector('a[rel="next"], .b-navigation__next a, a.b-navigation__next, .b-navigation a.next');
    return {items, next: next ? url(next.getAttribute('href'), true) : '', count: cards.length};
}

// The live list supplies the parenthesized original title/year and rating.
// Keep the catalog as the source of filtered links.
function suggestions(doc, origin, attempt) {
    const field = doc.querySelector('#search-field');
    const links = doc.querySelectorAll('#search-results li a');
    if (!links.length && field && doc.querySelector('#search-results') && attempt < 8) {
        if (attempt === 0) {
            field.focus();
            field.value = new URL(doc.location.href).searchParams.get('q') || '';
            field.dispatchEvent(new Event('input', {bubbles: true}));
            field.dispatchEvent(new KeyboardEvent('keyup', {bubbles: true}));
        }
        return {pending: true};
    }
    const result = catalog(doc, origin, 5);
    for (const link of links) {
        const item = result.items.find(entry => entry.href === link.href);
        if (!item) continue;
        const name = link.querySelector('.enty');
        const suffix = name && name.nextSibling;
        if (suffix && suffix.nodeType === 3) item.subtitle = suffix.textContent.trim();
        const rating = link.querySelector('.rating');
        if (rating) item.rating = rating.textContent.trim();
    }
    return result;
}
