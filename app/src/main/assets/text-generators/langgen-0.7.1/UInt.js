import {Register} from "./genes/Register.js"

export const UInt = Register.global("$hxClasses")["_UInt.UInt"] = 
class UInt {
	static toFloat(this1) {
		if (this1 < 0) {
			return 4294967296.0 + this1;
		} else {
			return this1 + 0.0;
		};
	}
	static get __name__() {
		return "_UInt.UInt_Impl_"
	}
	get __class__() {
		return UInt
	}
}

