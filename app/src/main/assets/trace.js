// Reports the page's finished requests and video state to the debug mode. Each call returns only the new requests.
(function () {
    if (typeof window.rezkaTrace !== 'function') {
        const LIMIT = 200;
        let queue = [];
        if (typeof PerformanceObserver === 'function') {
            new PerformanceObserver(list => list.getEntries().forEach(entry => {
                if (!/^https?:/i.test(entry.name)) return;
                queue.push({url: entry.name, type: entry.initiatorType || '', start: entry.startTime, time: Math.round(entry.duration),
                    size: entry.encodedBodySize || 0});
                if (queue.length > LIMIT) queue.shift();
            })).observe({type: 'resource', buffered: true});
        }
        window.rezkaTrace = () => {
            const now = performance.now();
            const loads = queue.map(({start, ...load}) => ({...load, ago: Math.round(now - start)}));
            queue = [];
            const videos = Array.from(document.querySelectorAll('video')).slice(0, 4).map(video => ({
                ready: video.readyState, network: video.networkState, error: video.error ? video.error.code : 0,
                paused: video.paused, width: video.videoWidth || 0, height: video.videoHeight || 0
            }));
            return {loads, videos, frames: document.querySelectorAll('iframe').length};
        };
    }
    return window.rezkaTrace();
})()
