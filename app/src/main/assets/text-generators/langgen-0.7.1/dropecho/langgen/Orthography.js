import {Random} from "../../seedyrng/Random.js"
import {Register} from "../../genes/Register.js"
import {Consts} from "./Consts.js"

export const Orthography = Register.global("$hxClasses")["dropecho.langgen.Orthography"] = 
class Orthography extends Register.inherits() {
	new(ortho, seed) {
		var random = new Random();
		if (seed != null) {
			random.setStringSeed(seed);
		};
		if (ortho == null) {
			this.ortho = {"consonants": Consts.getRandomCorthSet(random), "vowels": Consts.getRandomVorthSet(random)};
		} else {
			this.ortho = ortho;
		};
	}
	getOrthoChar($char) {
		if (this.ortho.consonants != null && this.ortho.consonants.inst.has($char)) {
			return this.ortho.consonants.inst.get($char);
		};
		if (this.ortho.vowels != null && this.ortho.vowels.inst.has($char)) {
			return this.ortho.vowels.inst.get($char);
		};
		if (Consts.default_ortho.inst.has($char)) {
			return Consts.default_ortho.inst.get($char);
		};
		return $char;
	}
	spell(s) {
		var _g = [];
		var _g1 = 0;
		var _g2 = s.split("");
		while (_g1 < _g2.length) _g.push(this.getOrthoChar(_g2[_g1++]));
		return _g.join("");
	}
	static get __name__() {
		return "dropecho.langgen.Orthography"
	}
	get __class__() {
		return Orthography
	}
}

