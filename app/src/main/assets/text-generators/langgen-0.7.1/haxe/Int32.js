import {Register} from "../genes/Register.js"

export const Int32 = Register.global("$hxClasses")["haxe._Int32.Int32"] = 
class Int32 {
	
	/**
	Compare `a` and `b` in unsigned mode.
	*/
	static ucompare(a, b) {
		if (a < 0) {
			if (b < 0) {
				return ~b - ~a | 0;
			} else {
				return 1;
			};
		};
		if (b < 0) {
			return -1;
		} else {
			return a - b | 0;
		};
	}
	static get __name__() {
		return "haxe._Int32.Int32_Impl_"
	}
	get __class__() {
		return Int32
	}
}

