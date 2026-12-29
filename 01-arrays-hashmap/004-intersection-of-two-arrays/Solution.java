// 349. Intersection of Two Arrays
// https://leetcode.com/problems/intersection-of-two-arrays/

import java.util.*;

/**
 * 给定两个数组 nums1 和 nums2 ，返回 它们的 交集 。输出结果中的每个元素一定是 唯一 的。我们可以 不考虑输出结果的顺序 。
 * 
 * 示例 1：
 * 输入：nums1 = [1,2,3,1], nums2 = [2,2]
 * 输出：[2]
 * 
 * 示例 2：
 * 输入：nums1 = [4,9,5], nums2 = [9,4,9,8,4]
 * 输出：[9,4]
 * 解释：[4,9] 也是可通过的
 */
public class Solution {
    public static void main(String args[]){
        Solution sl = new Solution();
        int [] nums1 = {1,2,3,1};
        int [] nums2 = {2,2};
        System.out.println(Arrays.toString(sl.intersection(nums1, nums2)));
    }
    public int[] intersection(int[] nums1, int[] nums2) {
        Set <Integer> source = new HashSet<>();
        Set <Integer> resSet = new HashSet<>();
        
        for (int i = 0; i < nums1.length; i ++){
            source.add(nums1[i]);
        }
        for (int i = 0; i < nums2.length; i ++){
            if(source.contains(nums2[i]))resSet.add(nums2[i]);
        }
        int [] res = new int[resSet.size()];
        int idex = 0;
        for(int num: resSet) res[idex++] = num;
        return res;
    }
}
