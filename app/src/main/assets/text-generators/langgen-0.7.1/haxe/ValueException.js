import {Exception} from "./Exception.js"
import {Register} from "../genes/Register.js"

/**
An exception containing arbitrary value.

This class is automatically used for throwing values, which don't extend `haxe.Exception`
or native exception type.
For example:
```haxe
throw "Terrible error";
```
will be compiled to
```haxe
throw new ValueException("Terrible error");
```
*/
export const ValueException = Register.global("$hxClasses")["haxe.ValueException"] = 
class ValueException extends Register.inherits(() => Exception, true) {
	new(value, previous, $native) {
		super.new(String(value), previous, $native);
		this.value = value;
	}
	static get __name__() {
		return "haxe.ValueException"
	}
	static get __super__() {
		return Exception
	}
	get __class__() {
		return ValueException
	}
}

