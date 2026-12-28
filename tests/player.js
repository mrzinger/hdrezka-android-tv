var styleNode, centered = false;
var document = {
    getElementById: function () { return styleNode; },
    createElement: function () { return {}; },
    head: { appendChild: function (style) { styleNode = style; } },
    querySelector: function () {
        return { scrollIntoView: function (args) { centered = args.block === 'center'; } };
    }
};
function checkPlayer() {
    if (!centered || !styleNode || !styleNode.textContent.includes('[data-premium="1"]') ||
        !styleNode.textContent.includes('display:none!important')) throw Error('player setup failed');
}
