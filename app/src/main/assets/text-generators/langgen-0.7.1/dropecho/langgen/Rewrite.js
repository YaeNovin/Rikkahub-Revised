import {ObjectMap} from "../../haxe/ds/ObjectMap.js"
import {Register} from "../../genes/Register.js"
import {EReg} from "../../EReg.js"

export const Rewrite = Register.global("$hxClasses")["dropecho.langgen.Rewrite"] = 
class Rewrite extends Register.inherits() {
	new(config) {
		this.rules = new ObjectMap();
		this.config = config;
		var _g = 0;
		var _g1 = this.config.rewriteset;
		while (_g < _g1.length) {
			var rule = _g1[_g];
			++_g;
			this.addRule(rule.character, rule.rule, rule.replaceWith);
		};
	}
	parseRule($char, rule) {
		var consts = this.config.consonants.join("");
		var vowels = this.config.vowels.join("");
		var _this_r = new RegExp("C", "g".split("u").join(""));
		rule = rule.replace(_this_r, "[" + consts + "]{1}");
		var _this_r1 = new RegExp("V", "g".split("u").join(""));
		rule = rule.replace(_this_r1, "[" + vowels + "]{1}");
		var _this_r2 = new RegExp("_", "g".split("u").join(""));
		rule = rule.replace(_this_r2, "(" + $char + ")");
		return rule;
	}
	addRule($char, rule, replaceWith) {
		var reg = new EReg(this.parseRule($char, rule), "g");
		this.rules.inst.set(reg, replaceWith);
	}
	rewrite(s) {
		var after = s;
		var this1 = this.rules;
		var _g_keys = this1.keys();
		while (_g_keys.hasNext()) {
			var key = _g_keys.next();
			var _g1_value = this1.get(key);
			after = after.replace(key.r, _g1_value);
		};
		return after;
	}
	static get __name__() {
		return "dropecho.langgen.Rewrite"
	}
	get __class__() {
		return Rewrite
	}
}

