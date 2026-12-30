var window = {};
performance.now = () => 1000;
var observed;
var PerformanceObserver = function (callback) { observed = callback; this.observe = function () {}; };
var video = {readyState: 1, networkState: 2, error: null, paused: true, videoWidth: 1920, videoHeight: 1080};
var document = {querySelectorAll: selector => selector === 'video' ? [video] : []};
function report(...entries) { observed({getEntries: () => entries}); }
function checkTrace(run) {
    const first = run();
    if (first.loads.length || first.frames !== 0) throw Error('empty page');
    if (JSON.stringify(first.videos) !== JSON.stringify([
        {ready: 1, network: 2, error: 0, paused: true, width: 1920, height: 1080}])) throw Error('video state');
    report({name: 'https://fixture.invalid/a.js', initiatorType: 'script', startTime: 400, duration: 12.6, encodedBodySize: 2048},
        {name: 'data:video/mp4;base64,AAAA', initiatorType: 'video', duration: 1});
    const {loads} = run();
    if (JSON.stringify(loads) !== JSON.stringify([
        {url: 'https://fixture.invalid/a.js', type: 'script', time: 13, size: 2048, ago: 600}])) throw Error('finished request');
    if (run().loads.length) throw Error('request reported twice');
    for (let i = 0; i < 300; i++) report({name: 'https://fixture.invalid/' + i, duration: 1});
    if (run().loads.length !== 200) throw Error('unbounded queue');
    video.error = {code: 4};
    if (run().videos[0].error !== 4) throw Error('video error');
}
