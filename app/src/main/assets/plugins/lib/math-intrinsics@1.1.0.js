/*!
 * math-intrinsics 1.1.0 (MIT), third-party code, packed unchanged by
 * tools/plugin_libs.py from https://registry.npmjs.org/math-intrinsics/-/math-intrinsics-1.1.0.tgz
 *
 * MIT License
 *
 * Copyright (c) 2024 ECMAScript Shims
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
define("math-intrinsics@1.1.0/abs.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./abs')} */
module.exports = Math.abs;
});

define("math-intrinsics@1.1.0/floor.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./floor')} */
module.exports = Math.floor;
});

define("math-intrinsics@1.1.0/isNaN.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./isNaN')} */
module.exports = Number.isNaN || function isNaN(a) {
	return a !== a;
};
});

define("math-intrinsics@1.1.0/max.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./max')} */
module.exports = Math.max;
});

define("math-intrinsics@1.1.0/min.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./min')} */
module.exports = Math.min;
});

define("math-intrinsics@1.1.0/pow.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./pow')} */
module.exports = Math.pow;
});

define("math-intrinsics@1.1.0/round.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./round')} */
module.exports = Math.round;
});

define("math-intrinsics@1.1.0/sign.js", {"./isNaN": "math-intrinsics@1.1.0/isNaN.js"}, function (require, module, exports) {
'use strict';

var $isNaN = require('./isNaN');

/** @type {import('./sign')} */
module.exports = function sign(number) {
	if ($isNaN(number) || number === 0) {
		return number;
	}
	return number < 0 ? -1 : +1;
};
});
