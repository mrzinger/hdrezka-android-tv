(function () {
    function check(ok, message) {
        if (!ok) throw new Error(message);
    }
    function card(path, name, premium) {
        return {
            textContent: name,
            className: 'b-content__inline_item',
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
            card('https://outside.example/', 'External'), card('javascript:void(0)', 'Invalid'),
            card('http://tv.example/insecure', 'HTTP')
        ],
        querySelector: () => ({ getAttribute: () => '/page/2/' })
    };
    const result = catalog(doc, 'https://tv.example');
    check(result.count === 9 && result.items.length === 1, 'filter and deduplicate');
    const movie = result.items[0];
    check(movie.title === 'Free' && movie.href === 'https://tv.example/films/1', 'title and URL');
    check(movie.image === 'https://images.example/cover.jpg', 'cover');
    check(result.next === 'https://tv.example/page/2/', 'next page');
    doc.querySelectorAll = () => [];
    doc.querySelector = () => null;
    check(catalog(doc, 'https://tv.example').items.length === 0, 'empty page');
    doc.body = {innerText: 'О нет! Доступ запрещён. Защищено Anubis'};
    check(catalog(doc, 'https://tv.example').gate === 'denied', 'denial with HTTP 200');
    doc.body.innerText = 'Checking your browser... Anubis';
    check(catalog(doc, 'https://tv.example').gate === 'checking', 'verification in progress');
})();
