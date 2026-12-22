// Los móviles con el navegador interno (Android System WebView) sin actualizar no tienen estas funciones, que usa el
// mapa 3D. Se añaden solo si faltan, también dentro del «worker», que no ve las de la página.
(function () {
  if (Object.hasOwn && [].at && "".at) return;
  var parche = 'if(!Object.hasOwn)Object.hasOwn=function(o,k){return Object.prototype.hasOwnProperty.call(o,k)};' +
    '[Array,String,Int8Array,Uint8Array,Uint8ClampedArray,Int16Array,Uint16Array,Int32Array,Uint32Array,Float32Array,Float64Array].forEach(function(C){' +
    'if(!C.prototype.at)Object.defineProperty(C.prototype,"at",{configurable:true,writable:true,value:function(n){n=Math.trunc(n)||0;if(n<0)n+=this.length;return this[n]}})});\n';
  (0, eval)(parche);
  var Original = window.Blob;
  window.Blob = function (partes, op) { return new Original(op && /javascript/.test(op.type) ? [parche].concat(partes) : partes || [], op); };
  window.Blob.prototype = Original.prototype;
})();
