(function () {
    if (document.getElementById('tv-style')) return;
    const style = document.createElement('style');
    style.id = 'tv-style';
    style.textContent = [
        'a[href*="/premium"]', '[data-premium="1"]', '.premium',
        '[class*="__premium"]', '[class*="-premium"]', '[title*="Premium"]',
        '[title*="Премиум"]', '[title*="Преміум"]'
    ].join(',') + '{display:none!important}';
    document.head.appendChild(style);
    const player = document.querySelector('#cdnplayer, #player, .b-player, video');
    if (player) player.scrollIntoView({block:'center'});
})();
