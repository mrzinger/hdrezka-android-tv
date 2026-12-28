(function () {
    function check(ok, message) {
        if (!ok) throw new Error(message);
    }
    function card(path, name, premium) {
        return {
            textContent: name,
            className: 'b-content__inline_item' + (premium === 'short' ? ' b-prem_item' : ''),
            getAttribute: key => key === 'data-premium' && premium === 'flag' ? '1' : null,
            querySelector: selector => {
                if (selector.includes('premium')) return premium === 'badge' ? {} : null;
                if (selector.endsWith(' a')) return {textContent: name, getAttribute: () => path};
                if (selector === 'img') return {getAttribute: () => '//images.example/cover.jpg'};
                return null;
            }
        };
    }
    const doc = {
        querySelectorAll: () => [
            card('/films/1', ' Free '), card('/films/1', 'Duplicate'),
            card('/films/2', 'Title Premium'), card('/films/3', 'Премиум'),
            card('/films/4', 'Paid', 'flag'), card('/films/5', 'Paid', 'badge'),
            card('/films/6', 'Paid', 'short'), card('https://outside.example/', 'External'), card('javascript:void(0)', 'Invalid'),
            card('http://tv.example/insecure', 'HTTP')
        ],
        querySelector: () => ({ getAttribute: () => '/page/2/' })
    };
    const result = catalog(doc, 'https://tv.example');
    check(result.count === 10 && result.items.length === 1, 'filter and deduplicate');
    const movie = result.items[0];
    check(movie.title === 'Free' && movie.href === 'https://tv.example/films/1', 'title and URL');
    check(movie.image === 'https://images.example/cover.jpg', 'cover');
    check(result.next === 'https://tv.example/page/2/', 'next page');
    const docCards = doc.querySelectorAll();
    doc.querySelectorAll = () => [
        ...docCards, card('/films/7', 'Второй'), card('/films/8', 'Третий')
    ];
    const preview = catalog(doc, 'https://tv.example', 2);
    check(preview.items.map(item => item.title).join(',') === 'Free,Второй',
        'suggestions limit applies after filtering in site order');
    check(catalog(doc, 'https://tv.example').items.length === 3, 'full search still includes all titles');
    const live = (path, text) => ({
        href: new URL(path, 'https://tv.example').href,
        querySelector: selector => selector === '.enty' ?
            {nextSibling: {nodeType: 3, textContent: text}} : {textContent: '8.50'}
    });
    const search = {
        querySelector: () => null,
        querySelectorAll: selector => selector === '#search-results li a' ? [
            live('/films/7', ' (Second, Part II, 2024)'),
            live('https://outside.example/films/1', ' (Wrong, 2023)'),
            live('/films/1', ' (2023)'),
            live('/films/9', ' (Other, 2022)')
        ] : doc.querySelectorAll()
    };
    const matches = suggestions(search, 'https://tv.example', 0).items;
    check(matches[1].subtitle === '(Second, Part II, 2024)' && matches[1].rating === '8.50',
        'match original title, year and rating by URL');
    check(matches[0].subtitle === '(2023)' && !matches[2].subtitle, 'year only and missing live entry');
    check(matches.every(item => item.image === movie.image), 'keep suggestion posters');
    const waiting = {
        querySelector: selector => selector.startsWith('#search-') ? {} : null,
        querySelectorAll: selector => selector === '#search-results li a' ? [] : doc.querySelectorAll()
    };
    check(suggestions(waiting, 'https://tv.example', 1).pending, 'wait for site suggestions');
    check(suggestions(waiting, 'https://tv.example', 8).items.length === 3, 'fallback when live list times out');
    doc.querySelectorAll = () => [];
    doc.querySelector = () => null;
    check(catalog(doc, 'https://tv.example').items.length === 0, 'empty page');
    doc.body = {innerText: 'О нет! Доступ запрещён. Защищено Anubis'};
    check(catalog(doc, 'https://tv.example').gate === 'denied', 'denial with HTTP 200');
    doc.body.innerText = 'Checking your browser... Anubis';
    check(catalog(doc, 'https://tv.example').gate === 'checking', 'verification in progress');
})();
