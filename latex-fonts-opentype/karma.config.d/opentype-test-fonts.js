// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
// Serve only the preverified test directory; browser tests never fetch upstream fonts.
const resourcePath = '/composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts/';
const fontRoot = process.env.OPENTYPE_TEST_RESOURCES.replace(/\\/g, '/') + resourcePath;
config.files.push({ pattern: fontRoot + '*', included: false, served: true, watched: false });
config.proxies = Object.assign({}, config.proxies, { [resourcePath]: '/absolute' + fontRoot });
