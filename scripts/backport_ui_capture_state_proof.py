"""Pure validation of native Atlas UI acknowledgement/render boundaries."""
import hashlib
import re

EXPECTED = {
    'atlas-ui-04-running': 'RUNNING',
    'atlas-ui-07-paused': 'PAUSED',
    'atlas-ui-08-resumed': 'RUNNING',
    'atlas-ui-09-cancelled': 'CANCELLED',
}
PATTERN = re.compile(r'\[atlas-ui-test\] rendered-state capture=([\w-]+) state=(\w+) acknowledgedFrame=(\d+) captureFrame=(\d+)')


def validate(log):
    rows = []
    for match in PATTERN.finditer(log):
        name, state, acknowledged, captured = match.groups()
        acknowledged, captured = int(acknowledged), int(captured)
        if name not in EXPECTED or state != EXPECTED[name] or captured - acknowledged < 3:
            raise ValueError('Atlas UI capture lacks the expected rendered acknowledgement')
        if rows and (captured <= rows[-1]['captureFrame'] or acknowledged < rows[-1]['captureFrame']):
            raise ValueError('Atlas UI rendered capture boundaries are not ordered')
        rows.append(dict(capture=name, state=state, acknowledgedFrame=acknowledged, captureFrame=captured))
    if [r['capture'] for r in rows] != list(EXPECTED):
        raise ValueError('Missing, duplicate or reordered Atlas UI rendered-state proof')
    return dict(status='PASS', kind='ACKNOWLEDGED_RENDERED_ATLAS_UI_STATES', records=rows,
                limits='Native acknowledgement and actual frame delay; screenshot content still requires visual inspection.')


def validate_pause_entry(image):
    """Check the label pixels in the fixture's default-font, GUI-scale-4 pause menu."""
    if image.size != (1920, 1080):
        raise ValueError('Expected the Atlas UI fixture framebuffer at 1920x1080')
    # Reviewed b15un05 pause capture. Sample the center of each GUI pixel in
    # the 68x8 text rectangle, ignoring the button texture and the world.
    pixels = image.convert('RGB').load()
    scale = 4
    left = image.width // scale - 108 + 17
    top = 6 + 6
    mask = bytes(255 if min(pixels[x * scale + 2, y * scale + 2]) >= 236 else 0
                 for y in range(top, top + 8) for x in range(left, left + 68))
    fingerprint = hashlib.sha256(mask).hexdigest()
    if fingerprint != '834b42c2bda3a3f58c8e333c991893a82f6072e56c748f079867b225e2afaf74':
        raise ValueError('First pause capture lacks the rendered RingWorld Map label')
    return {'capture': 'atlas-ui-01-pause-menu', 'labelMaskSha256': fingerprint}
