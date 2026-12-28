/*!
 * call-bind-apply-helpers 1.0.2 (MIT), third-party code, packed unchanged by
 * tools/plugin_libs.py from https://registry.npmjs.org/call-bind-apply-helpers/-/call-bind-apply-helpers-1.0.2.tgz
 *
 * MIT License
 *
 * Copyright (c) 2024 Jordan Harband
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
define("call-bind-apply-helpers@1.0.2/actualApply.js", {"./functionApply": "call-bind-apply-helpers@1.0.2/functionApply.js", "./functionCall": "call-bind-apply-helpers@1.0.2/functionCall.js", "./reflectApply": "call-bind-apply-helpers@1.0.2/reflectApply.js", "function-bind": "function-bind@1.1.2/index.js"}, function (require, module, exports) {
'use strict';

var bind = require('function-bind');

var $apply = require('./functionApply');
var $call = require('./functionCall');
var $reflectApply = require('./reflectApply');

/** @type {import('./actualApply')} */
module.exports = $reflectApply || bind.call($call, $apply);
});

define("call-bind-apply-helpers@1.0.2/functionApply.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./functionApply')} */
module.exports = Function.prototype.apply;
});

define("call-bind-apply-helpers@1.0.2/functionCall.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./functionCall')} */
module.exports = Function.prototype.call;
});

define("call-bind-apply-helpers@1.0.2/index.js", {"./actualApply": "call-bind-apply-helpers@1.0.2/actualApply.js", "./functionCall": "call-bind-apply-helpers@1.0.2/functionCall.js", "es-errors/type": "es-errors@1.3.0/type.js", "function-bind": "function-bind@1.1.2/index.js"}, function (require, module, exports) {
'use strict';

var bind = require('function-bind');
var $TypeError = require('es-errors/type');

var $call = require('./functionCall');
var $actualApply = require('./actualApply');

/** @type {(args: [Function, thisArg?: unknown, ...args: unknown[]]) => Function} TODO FIXME, find a way to use import('.') */
module.exports = function callBindBasic(args) {
	if (args.length < 1 || typeof args[0] !== 'function') {
		throw new $TypeError('a function is required');
	}
	return $actualApply(bind, $call, args);
};
});

define("call-bind-apply-helpers@1.0.2/reflectApply.js", {}, function (require, module, exports) {
'use strict';

/** @type {import('./reflectApply')} */
module.exports = typeof Reflect !== 'undefined' && Reflect && Reflect.apply;
});
