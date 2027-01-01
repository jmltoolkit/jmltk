class C {
    int other;
    void m() {
        $methodFrame(source = setOther(int)@sub2.Other){
            int other2 = other;
            int other3 = getOther();
        }
        other = 1;
    }
}

//? name: getOther()@(line 6,col 26) refers to getOther@(line 8,col 5) in sub2/Other.java
//? name: other@(line 5,col 26) refers to other@(line 4,col 5) in sub2/Other.java
//? name: other@(line 8,col 9) refers to other@(line 2,col 5) in C.java
//? type: getOther()@(line 6,col 26) refers to PrimitiveTypeUsage{name='int'}
//? type: other@(line 5,col 26) refers to PrimitiveTypeUsage{name='int'}
//? type: other@(line 8,col 9) refers to PrimitiveTypeUsage{name='int'}
