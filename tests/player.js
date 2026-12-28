var window = {};
var mode = false, picked = false, centered = false;
var video = {
    paused: true, src: 'movie', currentTime: 3, duration: 60,
    play: function () { this.paused = false; return Promise.resolve(); },
    pause: function () { this.paused = true; },
    matches: function (s) { return s === 'video'; },
    isConnected: true,
    classList: { add: function () {}, remove: function () {} },
    scrollIntoView: function () { centered = true; }
};
var choice = {
    textContent: 'Track A', matches: function () { return false; },
    querySelector: function () { return null; },
    classList: {contains: function () {return true;}},
    click: function () {picked = true;}
};
var document = {
    addEventListener: function () {},
    documentElement: {classList: {toggle: function (name, value) {mode = value;}}},
    createElement: function () { return {}; },
    head: { appendChild: function () {} },
    querySelector: function (sel) { return sel === 'video' ? video : null; },
    querySelectorAll: function (sel) {
        return sel.includes('translator') ? [choice, Object.assign({}, choice, {textContent:'Premium'})] : [];
    }
};
function checkPlayer() {
    const tv = window.rezkaTV;
    if (!mode || !tv('status').ready || tv('list',0).length !== 1) throw Error('TV mode or paid filtering');
    tv('pick',0,0);
    if (!picked || !tv('play') || video.paused) throw Error('track or play');
    tv('toggle');
    tv('seek',-10);
    if (!video.paused || video.currentTime !== 0) throw Error('pause or rewind');
    tv('seek',90);
    if (video.currentTime !== 60) throw Error('forward');
    tv('page');
    if (mode || !centered) throw Error('pointer fallback');
}
